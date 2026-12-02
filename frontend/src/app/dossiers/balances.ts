import { Component, input, signal } from '@angular/core';
import { BalanceFournisseurComponent } from './balance-fournisseur';
import { BalanceGeneraleComponent } from './balance-generale';

/** US-50, US-59 Onglet « Balance » : « Balance générale » ou « Balances tiers » (maquette « Balances tiers »). */
@Component({
  selector: 'app-balances',
  imports: [BalanceFournisseurComponent, BalanceGeneraleComponent],
  template: `
    <div class="choix-balance" role="group" aria-label="Balance affichée">
      <button type="button" class="bouton" [attr.aria-pressed]="vue() === 'generale'" (click)="vue.set('generale')">
        Balance générale
      </button>
      <button type="button" class="bouton" [attr.aria-pressed]="vue() === 'tiers'" (click)="vue.set('tiers')">
        Balances tiers
      </button>
    </div>
    @if (vue() === 'generale') {
      <app-balance-generale [dossierId]="dossierId()" />
    } @else {
      <app-balance-fournisseur [dossierId]="dossierId()" />
    }
  `,
  styleUrl: './grand-livre.scss',
})
export class BalancesComponent {
  readonly dossierId = input.required<number>();
  protected readonly vue = signal<'generale' | 'tiers'>('generale');
}
