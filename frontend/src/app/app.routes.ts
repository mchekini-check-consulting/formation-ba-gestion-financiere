import { Routes } from '@angular/router';
import { Landing } from './landing/landing';
import { sessionGuard } from './session/session.guard';

// Code splitting : chaque écran est chargé à la demande (loadComponent) ; seule la landing est
// dans le paquet initial, pour un premier affichage rapide.
export const routes: Routes = [
  { path: '', component: Landing, pathMatch: 'full' },
  { path: 'clients', loadComponent: () => import('./clients/clients').then((m) => m.Clients) },
  { path: 'items', loadComponent: () => import('./items-page/items-page').then((m) => m.ItemsPage) },
  // Authentification (EP-02) : US-03 connexion (sans code par email), US-06 mot de passe oublié.
  { path: 'connexion', loadComponent: () => import('./connexion/connexion').then((m) => m.Connexion) },
  // Ancien écran du code reçu par email (US-04, retiré) : renvoie vers la connexion.
  { path: 'verification-code', redirectTo: 'connexion' },
  { path: 'mot-de-passe-oublie', loadComponent: () => import('./mot-de-passe/mot-de-passe-oublie').then((m) => m.MotDePasseOublie) },
  { path: 'reinitialiser-mot-de-passe', loadComponent: () => import('./mot-de-passe/nouveau-mot-de-passe').then((m) => m.NouveauMotDePasse) },
  // US-36 : création du compte d'un cabinet (informations, code email, cabinet prêt).
  { path: 'creer-compte', loadComponent: () => import('./creer-compte/creer-compte').then((m) => m.CreerCompte) },
  // Pages connectées (US-07) : session vérifiée par le backend à chaque page ouverte.
  {
    path: '',
    loadComponent: () => import('./espace/espace').then((m) => m.Espace),
    canActivateChild: [sessionGuard],
    children: [
      // US-09 : liste des dossiers du cabinet.
      { path: 'dossiers', loadComponent: () => import('./dossiers/liste-dossiers').then((m) => m.ListeDossiers), data: { role: 'COLLABORATEUR' } },
      // US-10 : créer un dossier client, qui s'ouvre ensuite (RG3).
      { path: 'dossiers/nouveau', loadComponent: () => import('./dossiers/creer-dossier').then((m) => m.CreerDossier), data: { role: 'COLLABORATEUR' } },
      // US-11 : ouvrir un dossier (en-tête, onglets) ; droits vérifiés par le backend.
      { path: 'dossiers/:id', loadComponent: () => import('./dossiers/dossier').then((m) => m.Dossier), data: { role: 'COLLABORATEUR' } },
      // US-13 : aperçu et téléchargement d'une facture ; sans connexion, retour à la connexion (RG3).
      { path: 'dossiers/:id/factures/:factureId', loadComponent: () => import('./dossiers/apercu-facture').then((m) => m.ApercuFacture), data: { role: 'COLLABORATEUR' } },
      { path: 'espace-client', loadComponent: () => import('./espace/espace-client').then((m) => m.EspaceClient), data: { role: 'DIRIGEANT' } },
      // US-61 : transactions de l'entreprise, en lecture seule.
      { path: 'espace-client/banque', loadComponent: () => import('./espace/banque-client').then((m) => m.BanqueClient), data: { role: 'DIRIGEANT' } },
      // US-19 : équipe du cabinet, réservée à ses administrateurs (RG1).
      { path: 'equipe', loadComponent: () => import('./equipe/equipe').then((m) => m.Equipe), data: { role: 'COLLABORATEUR', administrateur: true } },
    ],
  },
  // Lien de l'email d'invitation (US-19) : activation du compte avec l'US-08.
  { path: 'activer-compte', loadComponent: () => import('./activation/activer-compte').then((m) => m.ActiverCompte) },
  // US-34 : pages légales du pied de page, publiques (sans connexion).
  { path: 'mentions-legales', loadComponent: () => import('./legal/page-legale').then((m) => m.PageLegale), data: { page: 'mentions-legales' } },
  { path: 'cgu', loadComponent: () => import('./legal/page-legale').then((m) => m.PageLegale), data: { page: 'cgu' } },
  { path: 'confidentialite', loadComponent: () => import('./legal/page-legale').then((m) => m.PageLegale), data: { page: 'confidentialite' } },
];
