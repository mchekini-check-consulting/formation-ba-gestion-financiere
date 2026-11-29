import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import {
  EtatsService,
  GrandLivre,
  csvGrandLivre,
  dateFr,
  montantOuVide,
  nomFichierCsv,
  solde,
  telechargerCsv,
} from './etats.service';

const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';
/** US-49 CA3 : compte (ou plage) sans mouvement sur la période. */
export const MESSAGE_SANS_MOUVEMENT = 'Aucun mouvement sur la période';

/**
 * US-49 Onglet « Grand livre » du dossier : lignes d'écriture regroupées par compte (RG1), avec solde
 * d'ouverture, solde progressif, totaux et solde de clôture (RG2) ; filtres période et plage de comptes
 * (RG3) ; export CSV (RG4).
 */
@Component({
  selector: 'app-grand-livre',
  templateUrl: './grand-livre.html',
  styleUrl: './grand-livre.scss',
})
export class GrandLivreComponent implements OnInit {
  private readonly service = inject(EtatsService);
  readonly dossierId = input.required<number>();

  protected readonly grandLivre = signal<GrandLivre | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly du = signal('');
  protected readonly au = signal('');
  protected readonly sansMouvement = MESSAGE_SANS_MOUVEMENT;
  protected readonly libellePeriode = computed(() => {
    const g = this.grandLivre();
    return g?.periodes.find((p) => p.code === g.periode)?.libelle ?? '';
  });

  ngOnInit(): void {
    this.charger(null);
  }

  /** RG3 : période choisie (null : la plus récente) et plage de comptes saisie. */
  charger(periode: string | null): void {
    this.erreur.set(null);
    this.service.grandLivre(this.dossierId(), periode, this.du(), this.au()).subscribe({
      next: (grandLivre) => this.grandLivre.set(grandLivre),
      error: (err: HttpErrorResponse) =>
        this.erreur.set(err.status === 400 && err.error?.message ? err.error.message : MESSAGE_INDISPONIBLE),
    });
  }

  filtrer(): void {
    this.charger(this.grandLivre()?.periode ?? null);
  }

  tousLesComptes(): void {
    this.du.set('');
    this.au.set('');
    this.filtrer();
  }

  /** RG4, CA2 : « grand-livre_boulangerie-dupont_2026-06.csv », mêmes lignes et totaux qu'à l'écran. */
  exporter(): void {
    const g = this.grandLivre();
    if (g?.periode) {
      telechargerCsv(nomFichierCsv('grand-livre', g.dossier, g.periode), csvGrandLivre(g));
    }
  }

  protected valeur(evenement: Event): string {
    return (evenement.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected montant(valeur: number): string {
    return montantOuVide(valeur);
  }

  protected solde(valeur: number): string {
    return solde(valeur);
  }

  protected date(date: string): string {
    return dateFr(date);
  }
}
