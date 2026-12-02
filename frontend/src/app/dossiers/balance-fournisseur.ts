import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import {
  BalanceTiers,
  EtatsService,
  csvBalanceTiers,
  dateFr,
  nomFichierCsv,
  soldeTiers,
  telechargerCsv,
} from './etats.service';

const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';
/** US-59 CA3 */
export const MESSAGE_AUCUNE_ECRITURE = 'Aucune écriture sur cette période';

const NOMBRE = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

/**
 * US-59 « Balance fournisseur · comptes 401 » (maquette « Dossier – Balances tiers ») : une ligne par
 * fournisseur (RG1), solde débiteur ou créditeur et total général (RG2), ses écritures au clic et
 * export CSV (RG4).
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
    this.service.balanceFournisseur(this.dossierId(), periode).subscribe({
      next: (balance) => this.balance.set(balance),
      error: () => this.erreur.set(MESSAGE_INDISPONIBLE),
    });
  }

  /** RG4 : ouvrir ou refermer les écritures d'un fournisseur. */
  basculer(compte: string): void {
    this.ouvert.update((actuel) => (actuel === compte ? null : compte));
  }

  /** RG4 : « balance-fournisseur_boulangerie-dupont_2026-06.csv ». */
  exporter(): void {
    const b = this.balance();
    if (b?.periode) {
      telechargerCsv(nomFichierCsv('balance-fournisseur', b.dossier, b.periode), csvBalanceTiers(b));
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
