import { Component, computed, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TIERS, euros, prixMensuel, trancheDe } from '../tarifs';

type Icone = 'banque' | 'lien' | 'document' | 'pourcentage' | 'graphique' | 'equipe' | 'depot' | 'tresorerie' | 'message';

// Tracés des icônes des fonctionnalités (traits de 24 x 24, couleur donnée par la tuile).
const ICONES: Record<Icone, string[]> = {
  banque: ['M3 10h18', 'M5 10v8', 'M9.5 10v8', 'M14.5 10v8', 'M19 10v8', 'M3 21h18', 'M12 3l9 5H3z'],
  lien: [
    'M10 13a5 5 0 0 0 7.07 0l3-3a5 5 0 0 0-7.07-7.07l-1.5 1.5',
    'M14 11a5 5 0 0 0-7.07 0l-3 3a5 5 0 0 0 7.07 7.07l1.5-1.5',
  ],
  document: ['M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z', 'M14 3v6h6', 'M12 18v-6', 'M9 15l3 3 3-3'],
  pourcentage: ['M19 5L5 19', 'M6.5 4a2.5 2.5 0 1 0 0 5a2.5 2.5 0 0 0 0-5z', 'M17.5 15a2.5 2.5 0 1 0 0 5a2.5 2.5 0 0 0 0-5z'],
  graphique: ['M3 3v18h18', 'M7 15l4-4 3 3 6-6'],
  equipe: [
    'M9 11a4 4 0 1 0 0-8a4 4 0 0 0 0 8z',
    'M2 21v-1a6 6 0 0 1 12 0v1',
    'M16 3.13a4 4 0 0 1 0 7.75',
    'M22 21v-1a6 6 0 0 0-4-5.65',
  ],
  depot: ['M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4', 'M17 8l-5-5-5 5', 'M12 3v12'],
  tresorerie: ['M3 7a2 2 0 0 1 2-2h14v4', 'M3 7v10a2 2 0 0 0 2 2h16V9H5a2 2 0 0 1-2-2z', 'M16 14h.01'],
  message: ['M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z'],
};

interface Tile {
  title: string;
  text: string;
  icone?: Icone;
}

interface Faq {
  q: string;
  a: string;
}

type Profile = 'cabinets' | 'entreprises';
type CookieChoice = 'accepted' | 'refused';

const COOKIE_STORAGE_KEY = 'pointeo.cookies';
const COOKIE_CHOICE_MONTHS = 6;
const DEFAULT_DOSSIERS = 300;

@Component({
  imports: [RouterLink],
  selector: 'app-landing',
  styleUrl: './landing.scss',
  templateUrl: './landing.html',
})
export class Landing {
  protected readonly tiers = TIERS;
  protected readonly icones = ICONES;
  protected readonly defaultDossiers = DEFAULT_DOSSIERS;

  protected readonly tiles: Record<Profile, Tile[]> = {
    cabinets: [
      {
        title: 'Synchronisation bancaire DSP2',
        icone: 'banque',
        text: 'Les comptes de vos clients lus par API chaque nuit, et en quelques minutes avec « Actualiser ».',
      },
      {
        title: 'Catégorisation et rapprochement',
        icone: 'lien',
        text: 'Chaque opération classée selon vos règles, reliée à sa facture, puis lettrée.',
      },
      {
        title: 'Écritures et export FEC',
        icone: 'document',
        text: 'Les écritures passées sur le plan comptable du dossier, contrôlées, puis exportées vers votre logiciel.',
      },
      {
        title: 'Préparation de la TVA',
        icone: 'pourcentage',
        text: 'TVA collectée et déductible calculée par taux, prête à déclarer.',
      },
      {
        title: 'Rapports financiers',
        icone: 'graphique',
        text: 'Compte de résultat, évolution sur 12 mois et répartition des charges, exportables en PDF.',
      },
      {
        title: 'Dossiers clients et équipe',
        icone: 'equipe',
        text: 'Un dossier par entreprise, créé à partir du SIREN, et chaque collaborateur avec son rôle.',
      },
    ],
    entreprises: [
      {
        title: 'Déposer factures et notes de frais',
        icone: 'depot',
        text: 'Glissez vos PDF ou photos ; vos tickets de notes de frais seront lus automatiquement.',
      },
      {
        title: 'Connecter sa banque',
        icone: 'banque',
        text: 'Autorisez la lecture de vos comptes, en lecture seule, sans jamais donner vos identifiants.',
      },
      {
        title: 'Trésorerie en temps réel',
        icone: 'tresorerie',
        text: 'Votre solde à jour et ce qui doit entrer et sortir dans les 30 prochains jours.',
      },
      {
        title: 'Échanges sécurisés avec le cabinet',
        icone: 'message',
        text: 'Un seul espace pour tout transmettre, même si vous dirigez plusieurs sociétés.',
      },
    ],
  };

  protected readonly upcoming: Tile[] = [
    { title: 'Synchronisation bancaire', text: 'Les opérations de vos clients chaque matin, en lecture seule.' },
    { title: 'Rapprochement automatique', text: 'Pointéo propose la facture de chaque opération, vous validez.' },
    { title: 'CRM', text: 'Vos échanges et missions avec chaque client.' },
  ];

  protected readonly included = [
    'Collaborateurs illimités, avec leurs rôles',
    'Espace client gratuit pour chaque entreprise suivie',
    "Dépôt des factures, hébergement dans l'Union européenne",
    'Mise en place : 1 500 € HT une seule fois, sans engagement',
  ];

  protected readonly faqs: Faq[] = [
    {
      q: 'Chaque collaborateur a-t-il son propre accès ?',
      a: 'Oui. L’administrateur invite chaque collaborateur avec un rôle : administrateur, associé ou comptable. Un comptable ne voit que les dossiers qui lui sont attribués.',
    },
    {
      q: 'Comment mon client accède-t-il à son espace ?',
      a: 'Depuis son dossier, vous l’invitez par email. Il choisit son mot de passe et accède à son espace de dépôt.',
    },
    {
      q: 'Quels fichiers mes clients peuvent-ils déposer ?',
      a: 'Des PDF, JPG et PNG, jusqu’à 10 Mo par fichier et 20 fichiers par dépôt.',
    },
    {
      q: 'Où sont stockées les factures ?',
      a: 'Dans l’Union européenne, chiffrées, et conservées 10 ans, la durée légale des pièces comptables.',
    },
    {
      q: 'Comment sont protégées mes données ?',
      a: 'Chaque cabinet ne voit que ses dossiers, chaque client que son entreprise, et un compte est bloqué après 3 mots de passe incorrects.',
    },
    {
      q: 'Quand arrivent les nouveaux modules ?',
      a: 'Synchronisation bancaire, rapprochement automatique et CRM sont visibles dans le menu de gauche avec la mention « Bientôt » et seront activés dans une prochaine version.',
    },
    {
      q: 'Pointéo remplace-t-il notre logiciel comptable ?',
      a: 'Non. Pointéo le complète : il prépare les écritures et les exporte au format FEC, que vous importez dans votre logiciel.',
    },
  ];

  protected readonly profile = signal<Profile>('cabinets');
  protected readonly openFaq = signal(0);
  /** Menu de navigation repliable sur mobile et tablette (< 1024 px). */
  protected readonly navOuverte = signal(false);
  protected readonly dossiers = signal(DEFAULT_DOSSIERS);
  protected readonly showCookies = signal(!this.hasValidCookieChoice());

  /** La tranche atteinte fixe le prix de tous les dossiers du cabinet. */
  protected readonly tier = computed(() => trancheDe(this.dossiers()));

  protected readonly total = computed(() => prixMensuel(this.dossiers()));

  protected euros(amount: number): string {
    return euros(amount);
  }

  protected toggleFaq(i: number): void {
    this.openFaq.update((open) => (open === i ? -1 : i));
  }

  protected setDossiers(event: Event): void {
    const value = Number((event.target as HTMLInputElement).value);
    this.dossiers.set(Math.max(0, Math.floor(value) || 0));
  }

  protected chooseCookies(choice: CookieChoice): void {
    const expiresAt = new Date();
    expiresAt.setMonth(expiresAt.getMonth() + COOKIE_CHOICE_MONTHS);
    localStorage.setItem(COOKIE_STORAGE_KEY, JSON.stringify({ choice, expiresAt }));
    this.showCookies.set(false);
  }

  private hasValidCookieChoice(): boolean {
    try {
      const stored = JSON.parse(localStorage.getItem(COOKIE_STORAGE_KEY) ?? 'null');
      return stored !== null && new Date(stored.expiresAt) > new Date();
    } catch {
      return false;
    }
  }
}
