import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import {
  FiltreSens,
  Transaction,
  duMois,
  filtrer,
  formaterDate,
  formaterMontant,
  moisCourant,
  totaux,
} from '../dossiers/transaction.service';
import { FILTRES_SENS, MESSAGE_VIDE } from '../dossiers/transactions-dossier';
import { EspaceClientService } from './espace-client.service';

const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';

/**
 * US-61 Page « Banque » de l'espace client : le dirigeant suit les entrées et sorties d'argent de son
 * entreprise, en lecture seule (RG4). Mêmes filtres et totaux que l'onglet Banque du cabinet (US-45) :
 * RG1 date, libellé, tiers, montant, « Entrée » en vert ou « Sortie » en rouge ; RG2 sens, mois (en
 * cours par défaut) et recherche ; RG3 entrées, sorties et solde de la période. RG5 (US-17) :
 * l'entreprise choisie dans le menu ; changer d'entreprise recharge la page.
 */
@Component({
  selector: 'app-banque-client',
  templateUrl: './banque-client.html',
  styleUrl: './banque-client.scss',
})
export class BanqueClient {
  private readonly espace = inject(EspaceClientService);

  protected readonly transactions = signal<Transaction[] | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly mois = signal(moisCourant());
  protected readonly sens = signal<FiltreSens>('TOUTES');
  protected readonly recherche = signal('');
  protected readonly filtresSens = FILTRES_SENS;
  protected readonly vide = MESSAGE_VIDE;
  /** US-17 : « Données de <entreprise> » rappelé sous le titre dès 2 entreprises. */
  protected readonly donneesDe = computed(() =>
    this.espace.entreprises().length > 1
      ? (this.espace.entrepriseAffichee()?.raisonSociale ?? null)
      : null,
  );

  /** RG2 : transactions du mois choisi. */
  private readonly periode = computed(() => duMois(this.transactions() ?? [], this.mois()));
  /** RG3 : totaux de toute la période (le filtre sens et la recherche ne changent que la liste). */
  protected readonly totauxPeriode = computed(() => totaux(this.periode()));
  /** RG1, RG2 : lignes affichées, déjà triées par le backend (les plus récentes d'abord). */
  protected readonly lignes = computed(() =>
    filtrer(this.periode(), this.sens(), this.recherche()),
  );
  /** US-58 : données de démonstration toujours signalées. */
  protected readonly demonstration = computed(() =>
    (this.transactions() ?? []).some((t) => t.source === 'BOUCHON'),
  );

  constructor() {
    // Au chargement, puis à chaque changement d'entreprise dans le menu (RG5).
    effect(() => {
      this.espace.entreprise();
      untracked(() => this.charger());
    });
  }

  private charger(): void {
    const entreprise = this.espace.entreprise();
    this.transactions.set(null);
    this.erreur.set(null);
    this.espace.transactions(entreprise).subscribe({
      next: (liste) => {
        if (this.espace.entreprise() === entreprise) {
          this.transactions.set(liste);
        }
      },
      // 403 : le serveur explique le refus (ex. compte rattaché à aucune entreprise) ; sinon message générique.
      error: (err: HttpErrorResponse) =>
        this.erreur.set(
          err.status === 403 && err.error?.message
            ? String(err.error.message)
            : MESSAGE_INDISPONIBLE,
        ),
    });
  }

  choisirMois(champ: HTMLInputElement): void {
    // Champ effacé : retour au mois en cours plutôt qu'une période vide, réaffiché dans le champ.
    this.mois.set(champ.value || moisCourant());
    champ.value = this.mois();
  }

  choisirSens(sens: FiltreSens): void {
    this.sens.set(sens);
  }

  chercher(texte: string): void {
    this.recherche.set(texte);
  }

  protected montant(valeur: number): string {
    return formaterMontant(valeur);
  }

  protected date(transaction: Transaction): string {
    return formaterDate(transaction.date);
  }
}
