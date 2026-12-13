import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnChanges, inject, input, signal } from '@angular/core';
import {
  LIBELLES_STATUT,
  Lettrage,
  RapprochementService,
  ReconciliationFacture,
  texteEtatPaiement,
  texteMotif,
} from './rapprochement.service';
import { formaterDate, formaterMontant } from './transaction.service';

/** Bloc indisponible : la fiche facture reste utilisable. */
export const MESSAGE_RECONCILIATION_INDISPONIBLE = 'Réconciliation momentanément indisponible.';

/** Aucune opération bancaire ne correspond à la facture. */
export const MESSAGE_AUCUNE_OPERATION = 'Aucune opération bancaire rapprochée';

/** US-26 RG3 : question posée avant d'annuler un lettrage. */
export const QUESTION_ANNULATION =
  'Annuler le lettrage ? La facture repassera « À payer » et le rapprochement sera à revalider dans l’onglet Banque.';

/** L'annulation n'a pas abouti et le backend n'a pas donné de raison. */
export const MESSAGE_ANNULATION_IMPOSSIBLE = 'Annulation du lettrage impossible pour le moment. Réessayez plus tard.';

/**
 * US-25 Bloc « Réconciliation » de la fiche facture : l'opération bancaire rapprochée, validée par la
 * comptable ou seulement proposée par Pointéo (à valider dans l'onglet Banque), son statut et l'écart.
 * US-26 : état de paiement (Payée, Partiellement payée et reste dû, À payer), annulation du lettrage après
 * confirmation (RG3) et lettrages annulés.
 */
@Component({
  selector: 'app-reconciliation-facture',
  templateUrl: './reconciliation-facture.html',
  styleUrl: './reconciliation-facture.scss',
})
export class BlocReconciliation implements OnChanges {
  private readonly service = inject(RapprochementService);
  readonly dossierId = input.required<string>();
  readonly factureId = input.required<number>();
  protected readonly reconciliation = signal<ReconciliationFacture | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly libellesStatut = LIBELLES_STATUT;
  protected readonly aucune = MESSAGE_AUCUNE_OPERATION;
  protected readonly alerte = signal<string | null>(null);
  protected readonly annulationEnCours = signal(false);

  ngOnChanges(): void {
    this.reconciliation.set(null);
    this.erreur.set(null);
    this.alerte.set(null);
    this.service.deLaFacture(this.dossierId(), this.factureId()).subscribe({
      next: (r) => this.reconciliation.set(r),
      error: () => this.erreur.set(MESSAGE_RECONCILIATION_INDISPONIBLE),
    });
  }

  /** US-26 RG3 : annuler le lettrage après confirmation ; le bloc est remplacé par la réponse. */
  protected annuler(): void {
    if (this.annulationEnCours() || !window.confirm(QUESTION_ANNULATION)) {
      return;
    }
    this.alerte.set(null);
    this.annulationEnCours.set(true);
    this.service.annulerLettrage(this.dossierId(), this.factureId()).subscribe({
      next: (r) => {
        this.reconciliation.set(r);
        this.annulationEnCours.set(false);
      },
      error: (err: HttpErrorResponse) => {
        this.alerte.set(err.error?.message ?? MESSAGE_ANNULATION_IMPOSSIBLE);
        this.annulationEnCours.set(false);
      },
    });
  }

  protected etatPaiement(lettrage: Lettrage | null): string {
    return texteEtatPaiement(lettrage);
  }

  protected motif(r: ReconciliationFacture): string | null {
    return texteMotif(r);
  }

  protected montant(valeur: number): string {
    return formaterMontant(valeur);
  }

  protected date(valeur: string): string {
    return formaterDate(valeur);
  }

  /** « 2026-11-30T09:00:00Z » -> « 30/11/2026 », à l'heure de Paris. */
  protected jour(instant: string): string {
    return new Intl.DateTimeFormat('fr-FR', { timeZone: 'Europe/Paris' }).format(new Date(instant));
  }
}
