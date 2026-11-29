import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { Balance, EtatsService, csvBalance, montantOuVide, nomFichierCsv, telechargerCsv } from './etats.service';

const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';
/** US-50 CA1 */
export const MESSAGE_EQUILIBREE = 'Balance équilibrée';

const EUROS = new Intl.NumberFormat('fr-FR', { style: 'currency', currency: 'EUR' });

/** US-50 CA3 : « Balance déséquilibrée : écart de 10,00 € ». */
export function messageEcart(ecart: number): string {
  return `Balance déséquilibrée : écart de ${EUROS.format(ecart)}`;
}

/**
 * US-50 Onglet « Balance » du dossier : une ligne par compte mouvementé sur la période (RG1),
 * sous-totaux par classe et total général (RG2), contrôle d'équilibre (RG3), export CSV (RG4).
 */
@Component({
  selector: 'app-balance-generale',
  templateUrl: './balance-generale.html',
  styleUrl: './grand-livre.scss',
})
export class BalanceGeneraleComponent implements OnInit {
  private readonly service = inject(EtatsService);
  readonly dossierId = input.required<number>();

  protected readonly balance = signal<Balance | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly equilibree = MESSAGE_EQUILIBREE;
  protected readonly libellePeriode = computed(() => {
    const b = this.balance();
    return b?.periodes.find((p) => p.code === b.periode)?.libelle ?? '';
  });

  ngOnInit(): void {
    this.charger(null);
  }

  charger(periode: string | null): void {
    this.erreur.set(null);
    this.service.balance(this.dossierId(), periode).subscribe({
      next: (balance) => this.balance.set(balance),
      error: () => this.erreur.set(MESSAGE_INDISPONIBLE),
    });
  }

  /** RG4 : « balance_boulangerie-dupont_2026-06.csv », même nommage que le grand livre. */
  exporter(): void {
    const b = this.balance();
    if (b?.periode) {
      telechargerCsv(nomFichierCsv('balance', b.dossier, b.periode), csvBalance(b));
    }
  }

  protected valeur(evenement: Event): string {
    return (evenement.target as HTMLSelectElement).value;
  }

  protected montant(valeur: number): string {
    return montantOuVide(valeur);
  }

  protected total(valeur: number): string {
    return EUROS.format(valeur);
  }

  protected ecart(valeur: number): string {
    return messageEcart(valeur);
  }
}
