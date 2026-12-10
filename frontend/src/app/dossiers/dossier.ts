import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { BalancesComponent } from './balances';
import { ComptablesDossierComponent } from './comptables-dossier';
import { ExportFecComponent } from './export-fec';
import { GrandLivreComponent } from './grand-livre';
import { DossierClient, DossierService, EtatEspaceClient, LIBELLES_ETAT, formaterSiren } from './dossier.service';
import { FacturesDossier } from './factures-dossier';
import { InvitationDirigeant } from './invitation-dirigeant';
import { JournalEcrituresComponent } from './journal-ecritures';
import { PlanComptableDossier } from './plan-comptable-dossier';
import { RapprochementBancaireComponent } from './rapprochement-bancaire';
import { TransactionsDossier } from './transactions-dossier';

/**
 * US-11 RG2 : onglets du dossier, « Factures fournisseurs » ouvert par défaut ; US-45 : « Banque » ;
 * US-47 : « Écritures » ; US-49 : « Grand livre » ; US-50 : « Balance » ; US-40 : « Export FEC » ;
 * US-41 : « Plan comptable » ; US-48 : « Rapprochement ».
 */
export type Onglet =
  | 'fournisseurs'
  | 'clients'
  | 'banque'
  | 'ecritures'
  | 'rapprochement'
  | 'grand-livre'
  | 'balance'
  | 'export'
  | 'plan';

export const ONGLETS: { id: Onglet; libelle: string }[] = [
  { id: 'fournisseurs', libelle: 'Factures fournisseurs' },
  { id: 'clients', libelle: 'Factures clients' },
  { id: 'banque', libelle: 'Banque' },
  { id: 'ecritures', libelle: 'Écritures' },
  { id: 'rapprochement', libelle: 'Rapprochement' },
  { id: 'grand-livre', libelle: 'Grand livre' },
  { id: 'balance', libelle: 'Balance' },
  { id: 'export', libelle: 'Export FEC' },
  { id: 'plan', libelle: 'Plan comptable' },
];

/** US-11 RG3 : dossier inexistant, d'un autre cabinet ou adresse tapée à la main. */
export const MESSAGE_INTROUVABLE = 'Dossier introuvable ou accès non autorisé';
const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';

/** US-11 Ouvrir un dossier (US-10 RG3 : le dossier créé s'ouvre ici). */
@Component({
  imports: [
    RouterLink,
    BalancesComponent,
    ComptablesDossierComponent,
    ExportFecComponent,
    FacturesDossier,
    GrandLivreComponent,
    InvitationDirigeant,
    JournalEcrituresComponent,
    PlanComptableDossier,
    RapprochementBancaireComponent,
    TransactionsDossier,
  ],
  selector: 'app-dossier',
  templateUrl: './dossier.html',
  styleUrl: './dossier.scss',
})
export class Dossier implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly dossiers = inject(DossierService);
  protected readonly dossier = signal<DossierClient | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly onglet = signal<Onglet>('fournisseurs');
  protected readonly onglets = ONGLETS;

  ngOnInit(): void {
    this.route.paramMap.subscribe((parametres) => {
      this.dossier.set(null);
      this.erreur.set(null);
      // Retour de l'aperçu d'une facture (US-13) : même onglet qu'avant.
      const demande = this.route.snapshot?.queryParamMap.get('onglet');
      this.onglet.set(ONGLETS.find((o) => o.id === demande)?.id ?? 'fournisseurs');
      // Le serveur vérifie les droits (RG3) : l'adresse est transmise telle quelle.
      this.dossiers.consulter(parametres.get('id') ?? '').subscribe({
        next: (dossier) => this.dossier.set(dossier),
        error: (err: HttpErrorResponse) =>
          this.erreur.set([400, 403, 404].includes(err.status) ? MESSAGE_INTROUVABLE : MESSAGE_INDISPONIBLE),
      });
    });
  }

  choisir(onglet: Onglet): void {
    this.onglet.set(onglet);
  }

  /**
   * Clavier des onglets (WAI-ARIA « tabs ») : flèches gauche/droite, Début et Fin changent d'onglet et
   * y placent le focus ; un seul onglet est atteignable par Tab (celui qui est affiché).
   */
  protected clavierOnglets(evenement: KeyboardEvent): void {
    const index = ONGLETS.findIndex((o) => o.id === this.onglet());
    const cibles: Record<string, number> = {
      ArrowRight: (index + 1) % ONGLETS.length,
      ArrowLeft: (index - 1 + ONGLETS.length) % ONGLETS.length,
      Home: 0,
      End: ONGLETS.length - 1,
    };
    const cible = cibles[evenement.key];
    if (cible === undefined) {
      return;
    }
    evenement.preventDefault();
    this.choisir(ONGLETS[cible].id);
    const liste = (evenement.currentTarget as HTMLElement | null) ?? null;
    liste?.querySelector<HTMLElement>(`#onglet-${ONGLETS[cible].id}`)?.focus();
  }

  /** US-14 RG3 : Non invité -> Invité après l'invitation. */
  changerEtat(etat: EtatEspaceClient): void {
    this.dossier.update((dossier) => (dossier ? { ...dossier, etatEspaceClient: etat } : dossier));
  }

  protected siren(dossier: DossierClient): string {
    return formaterSiren(dossier.siren);
  }

  protected libelleEtat(etat: EtatEspaceClient): string {
    return LIBELLES_ETAT[etat];
  }
}
