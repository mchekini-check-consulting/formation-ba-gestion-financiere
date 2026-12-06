import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Transaction, formaterMontant, moisCourant } from '../dossiers/transaction.service';
import { EspaceClientService } from './espace-client.service';
import {
  GRANULARITES,
  Granularite,
  MESSAGE_AUCUNE_SORTIE,
  MESSAGE_AUCUNE_TRANSACTION,
  Periode,
  parPeriode,
  repartitionSorties,
} from './graphiques';

export const MESSAGE_GRAPHIQUES_INDISPONIBLES =
  'Graphiques momentanément indisponibles. Réessayez plus tard.';

/**
 * US-62 Graphiques de l'accueil de l'espace client : ce qui rentre et ce qui sort, d'un coup d'œil.
 * RG1 barres entrées (vert) / sorties (rouge) sur les 6 dernières périodes ; RG2 sorties de la période
 * choisie par tiers principal ; RG3 mois, trimestre ou année, totaux identiques à la liste (US-61) ;
 * RG4 montant exact au survol, couleurs doublées d'un libellé ; RG5 message sans transaction.
 * US-17 : l'entreprise choisie dans le menu ; la changer recharge les graphiques.
 */
@Component({
  selector: 'app-graphiques-client',
  templateUrl: './graphiques-client.html',
  styleUrl: './graphiques-client.scss',
})
export class GraphiquesClient {
  private readonly espace = inject(EspaceClientService);

  protected readonly transactions = signal<Transaction[] | null>(null);
  protected readonly erreur = signal(false);
  protected readonly granularite = signal<Granularite>('MOIS');
  /** Période cliquée ; null = la plus récente. */
  protected readonly choisie = signal<string | null>(null);
  protected readonly granularites = GRANULARITES;
  protected readonly aucuneTransaction = MESSAGE_AUCUNE_TRANSACTION;
  protected readonly aucuneSortie = MESSAGE_AUCUNE_SORTIE;
  protected readonly indisponible = MESSAGE_GRAPHIQUES_INDISPONIBLES;
  /** « Par mois », « Par trimestre », « Par année ». */
  protected readonly titreBarres = computed(
    () =>
      `Par ${(GRANULARITES.find((g) => g.id === this.granularite())?.libelle ?? '').toLowerCase()}`,
  );

  /** RG1, RG3 : les 6 dernières périodes, jusqu'à la période en cours. */
  protected readonly periodes = computed(() =>
    parPeriode(this.transactions() ?? [], moisCourant(), this.granularite()),
  );
  /** RG5 : aucune transaction sur les périodes affichées. */
  protected readonly vide = computed(() => this.periodes().every((p) => p.nombre === 0));
  /** Plus grand montant affiché : sert d'échelle aux barres. */
  private readonly echelle = computed(() =>
    Math.max(...this.periodes().flatMap((p) => [p.totaux.entrees, p.totaux.sorties])),
  );
  protected readonly periodeChoisie = computed(() => {
    const periodes = this.periodes();
    return periodes.find((p) => p.cle === this.choisie()) ?? periodes[periodes.length - 1];
  });
  /** RG2 : sorties de la période choisie par tiers. */
  protected readonly repartition = computed(() =>
    repartitionSorties(this.transactions() ?? [], this.periodeChoisie().cle, this.granularite()),
  );

  constructor() {
    // Au chargement, puis à chaque changement d'entreprise dans le menu (US-17).
    effect(() => {
      this.espace.entreprise();
      untracked(() => this.charger());
    });
  }

  private charger(): void {
    const entreprise = this.espace.entreprise();
    this.transactions.set(null);
    this.erreur.set(false);
    this.choisie.set(null);
    this.espace.transactions(entreprise).subscribe({
      next: (liste) => {
        if (this.espace.entreprise() === entreprise) {
          this.transactions.set(liste);
        }
      },
      error: () => this.erreur.set(true),
    });
  }

  /** RG3 : changer de période recalcule les graphiques ; la plus récente est choisie. */
  choisirGranularite(granularite: Granularite): void {
    this.granularite.set(granularite);
    this.choisie.set(null);
  }

  choisirPeriode(periode: Periode): void {
    this.choisie.set(periode.cle);
  }

  /** Hauteur d'une barre en % de la plus haute ; une barre non nulle reste visible. */
  protected hauteur(montant: number): string {
    const echelle = this.echelle();
    if (montant <= 0 || echelle <= 0) {
      return '0%';
    }
    return `${Math.max(2, (montant * 100) / echelle)}%`;
  }

  protected montant(valeur: number): string {
    return formaterMontant(valeur);
  }

  /** RG4 : lecture d'une colonne par un lecteur d'écran. */
  protected description(periode: Periode): string {
    return `${periode.libelle} : entrées ${this.montant(periode.totaux.entrees)}, sorties ${this.montant(periode.totaux.sorties)}`;
  }
}
