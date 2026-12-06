import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import {
  BalanceTiers,
  EtatsService,
  TypeTiers,
  csvBalanceTiers,
  dateFr,
  nomFichierCsv,
  soldeTiers,
  telechargerCsv,
} from './etats.service';

const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';
/** US-59 CA3, US-60 CA3 */
export const MESSAGE_AUCUNE_ECRITURE = 'Aucune écriture sur cette période';

const NOMBRE = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

/** Textes de chaque balance tiers (maquette « Dossier – Balances tiers »). */
export const BALANCES_TIERS: Record<TypeTiers, { bouton: string; titre: string; vide: string }> = {
  fournisseur: {
    bouton: 'Balance fournisseur',
    titre: 'Balance fournisseur · comptes 401',
    vide: "Les comptes 401 apparaissent dès qu'une facture fournisseur est validée.",
  },
  client: {
    bouton: 'Balance client',
    titre: 'Balance client · comptes 411',
    vide: "Les comptes 411 apparaissent dès qu'une facture client est validée.",
  },
};

/**
 * US-59 « Balance fournisseur · comptes 401 » et US-60 « Balance client · comptes 411 » (maquette
 * « Dossier – Balances tiers ») : une ligne par tiers (RG1), solde débiteur ou créditeur et total
 * général (RG2), ses écritures au clic et export CSV (RG4).
 */
@Component({
  selector: 'app-balance-fournisseur',
  templateUrl: './balance-fournisseur.html',
  styleUrl: './grand-livre.scss',
})
export class BalanceFournisseurComponent implements OnInit {
  private readonly service = inject(EtatsService);
  readonly dossierId = input.required<number>();

  protected readonly balance = signal<BalanceTiers | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly ouvert = signal<string | null>(null);
  protected readonly tiers = signal<TypeTiers>('fournisseur');
  protected readonly types: TypeTiers[] = ['fournisseur', 'client'];
  protected readonly textes = BALANCES_TIERS;
  protected readonly aucuneEcriture = MESSAGE_AUCUNE_ECRITURE;
  protected readonly libellePeriode = computed(() => {
    const b = this.balance();
    return b?.periodes.find((p) => p.code === b.periode)?.libelle ?? '';
  });

  ngOnInit(): void {
    this.charger(null);
  }

  charger(periode: string | null): void {
    this.erreur.set(null);
    this.ouvert.set(null);
    this.service.balanceTiers(this.dossierId(), this.tiers(), periode).subscribe({
      next: (balance) => this.balance.set(balance),
      error: () => this.erreur.set(MESSAGE_INDISPONIBLE),
    });
  }

  /** Maquette : « Balance fournisseur » | « Balance client », même période. */
  choisir(tiers: TypeTiers): void {
    if (tiers !== this.tiers()) {
      this.tiers.set(tiers);
      this.charger(this.balance()?.periode ?? null);
    }
  }

  /** RG4 : ouvrir ou refermer les écritures d'un fournisseur. */
  basculer(compte: string): void {
    this.ouvert.update((actuel) => (actuel === compte ? null : compte));
  }

  /** RG4 : « balance-fournisseur_boulangerie-dupont_2026-06.csv », « balance-client_… ». */
  exporter(): void {
    const b = this.balance();
    if (b?.periode) {
      telechargerCsv(nomFichierCsv(`balance-${this.tiers()}`, b.dossier, b.periode), csvBalanceTiers(b));
    }
  }

  protected valeur(evenement: Event): string {
    return (evenement.target as HTMLSelectElement).value;
  }

  protected montant(valeur: number): string {
    return valeur === 0 ? '' : NOMBRE.format(valeur);
  }

  protected total(valeur: number): string {
    return NOMBRE.format(valeur);
  }

  protected solde(debiteur: number, crediteur: number): string {
    return soldeTiers(debiteur, crediteur);
  }

  /** RG2, RG3 : total général net, égal au solde du 401 de la balance générale. */
  protected soldeNet(b: BalanceTiers): string {
    const net = Math.round((b.soldeCrediteur - b.soldeDebiteur) * 100) / 100;
    return soldeTiers(Math.max(-net, 0), Math.max(net, 0));
  }

  protected date(valeur: string): string {
    return dateFr(valeur);
  }
}
