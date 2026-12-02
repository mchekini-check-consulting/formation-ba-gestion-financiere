import { Component, OnChanges, inject, input, signal } from '@angular/core';
import { LIBELLES_STATUT, RapprochementService, ReconciliationFacture, texteMotif } from './rapprochement.service';
import { formaterDate, formaterMontant } from './transaction.service';

/** Bloc indisponible : la fiche facture reste utilisable. */
export const MESSAGE_RECONCILIATION_INDISPONIBLE = 'Réconciliation momentanément indisponible.';

/** Aucune opération bancaire ne correspond à la facture. */
export const MESSAGE_AUCUNE_OPERATION = 'Aucune opération bancaire rapprochée';

/**
 * US-25 Bloc « Réconciliation » de la fiche facture : l'opération bancaire rapprochée, validée par la
 * comptable ou seulement proposée par Pointéo (à valider dans l'onglet Banque), son statut et l'écart.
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

  ngOnChanges(): void {
    this.reconciliation.set(null);
    this.erreur.set(null);
    this.service.deLaFacture(this.dossierId(), this.factureId()).subscribe({
      next: (r) => this.reconciliation.set(r),
      error: () => this.erreur.set(MESSAGE_RECONCILIATION_INDISPONIBLE),
    });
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
