import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../connexion/auth.service';
import { InactiviteService } from '../session/inactivite.service';
import { SessionService } from '../session/session.service';
import { Entreprise, EspaceClientService, initiales, sirenLisible } from './espace-client.service';

/**
 * Cadre des pages connectées (design « Moderne et vif ») : barre de menu en haut, « Se déconnecter »
 * (US-07 RG1) et avertissement 2 minutes avant l'expiration (US-07 RG2, maquette « Session expirée »).
 * US-17 RG2 : pour un dirigeant d'au moins 2 entreprises, sélecteur d'entreprise à côté du logo
 * (maquette « Espace client »).
 */
@Component({
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  selector: 'app-espace',
  styleUrl: './espace.scss',
  templateUrl: './espace.html',
})
export class Espace implements OnInit, OnDestroy {
  private readonly auth = inject(AuthService);
  private readonly session = inject(SessionService);
  private readonly router = inject(Router);
  protected readonly inactivite = inject(InactiviteService);
  protected readonly espaceClient = inject(EspaceClientService);
  protected readonly initiales = initiales;
  protected readonly sirenLisible = sirenLisible;
  protected readonly listeOuverte = signal(false);
  /** Menu repliable sur mobile et tablette (< 1024 px) ; barre toujours visible au-delà. */
  protected readonly menuOuvert = signal(false);

  protected readonly utilisateur = this.session.utilisateur;
  protected readonly collaborateur = computed(() => this.utilisateur()?.role === 'COLLABORATEUR');
  protected readonly initialesUtilisateur = computed(() =>
    (this.utilisateur()?.nomAffiche ?? '')
      .split(/\s+/)
      .filter(Boolean)
      .map((mot) => mot[0].toUpperCase())
      .slice(0, 2)
      .join(''),
  );
  protected readonly compteARebours = computed(() => {
    const secondes = this.inactivite.secondesRestantes() ?? 0;
    return `${Math.floor(secondes / 60)}:${String(secondes % 60).padStart(2, '0')}`;
  });

  ngOnInit(): void {
    this.inactivite.demarrer();
    if (this.utilisateur()?.role === 'DIRIGEANT') {
      this.espaceClient.chargerEntreprises();
    }
  }

  /** US-17 RG3 : l'entreprise choisie devient celle de tous les écrans de l'espace client. */
  protected choisirEntreprise(entreprise: Entreprise): void {
    this.espaceClient.entreprise.set(entreprise.id);
    this.listeOuverte.set(false);
    this.menuOuvert.set(false);
  }

  /** Pastilles de la maquette : orangée pour la première entreprise, bleu-gris pour les suivantes. */
  protected teinte(index: number): string {
    return index % 2 === 0 ? 'pastille--orange' : 'pastille--bleue';
  }

  /** Sélecteur d'entreprise : ouvre ou ferme la liste. */
  protected ouvrirSelecteur(): void {
    this.listeOuverte.update((ouverte) => !ouverte);
  }

  ngOnDestroy(): void {
    this.inactivite.arreter();
  }

  /** US-07 RG1 : ferme la session et ramène à l'écran de connexion. */
  protected seDeconnecter(): void {
    const jeton = this.session.jeton();
    this.inactivite.arreter();
    this.auth.deconnecter(jeton).subscribe({ error: () => undefined });
    this.session.fermer();
    void this.router.navigate(['/connexion'], { queryParams: { raison: 'deconnexion' } });
  }
}
