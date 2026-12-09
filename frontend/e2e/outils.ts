import { APIRequestContext, Page, expect } from '@playwright/test';
import { basename, resolve } from 'node:path';

// Comptes de démonstration (backend : migrations V6 et V25), mot de passe commun.
export const JEAN = 'jean.dupont@cabinet-test.fr';
export const SOPHIE = 'sophie.martin@boulangerie-test.fr';
export const MOT_DE_PASSE = 'Pointeo2026!';

/** Mot de passe des cabinets créés par les tests (nouveauCabinet). */
export const MOT_DE_PASSE_CABINET = 'Pointeo2026!!';

/** Factures d'exemple du backend (lues sans Tesseract : PDF avec texte). */
export const FACTURE_EDF = resolve('..', 'backend', 'src', 'test', 'resources', 'exemples', 'facture-electricite-octobre.pdf');
export const FACTURE_CLIENT = resolve('..', 'backend', 'src', 'test', 'resources', 'exemples', 'facture-client-0042.pdf');

// Mailpit (backend/compose.yaml) : les codes et liens partent uniquement par email,
// le backend n'en affiche jamais à l'écran.
const MAILPIT = process.env['MAILPIT_URL'] ?? 'http://localhost:8025';

interface ResumeEmail {
  ID: string;
}

async function derniersEmails(request: APIRequestContext, destinataire: string): Promise<ResumeEmail[]> {
  const reponse = await request.get(`${MAILPIT}/api/v1/search`, { params: { query: `to:"${destinataire}"` } });
  expect(reponse.ok(), `Mailpit joignable sur ${MAILPIT}`).toBeTruthy();
  return ((await reponse.json()) as { messages: ResumeEmail[] }).messages;
}

/**
 * Lance une action qui envoie un email puis renvoie le texte du nouvel email reçu par ce
 * destinataire (attend son arrivée dans Mailpit).
 */
export async function emailRecuApres(
  request: APIRequestContext,
  destinataire: string,
  action: () => Promise<unknown>,
): Promise<string> {
  const avant = new Set((await derniersEmails(request, destinataire)).map((m) => m.ID));
  await action();
  let nouveau: ResumeEmail | undefined;
  await expect
    .poll(async () => {
      nouveau = (await derniersEmails(request, destinataire)).find((m) => !avant.has(m.ID));
      return nouveau !== undefined;
    }, { message: `email reçu par ${destinataire}`, timeout: 15_000 })
    .toBe(true);
  const message = await request.get(`${MAILPIT}/api/v1/message/${nouveau!.ID}`);
  return ((await message.json()) as { Text: string }).Text;
}

/** Lien (…/chemin?jeton=…) contenu dans un email, réduit à son chemin pour le serveur de test. */
export function lienDansEmail(texte: string, chemin: string): string {
  const lien = new RegExp(`/${chemin}\\?jeton=\\S+`).exec(texte)?.[0];
  expect(lien, `lien /${chemin} dans l'email`).toBeTruthy();
  return lien!;
}

/** Tests lancés sur un environnement en ligne (E2E_URL) plutôt que sur le poste. */
export const EN_LIGNE = !!process.env['E2E_URL'];

/**
 * Adresse du backend vue par le navigateur, calculée depuis celle de la page comme apiBase()
 * (src/app/api.ts) : relais /api en local, gateway en ligne.
 */
export function adresseApi(page: Page): string {
  const { origin, hostname } = new URL(page.url());
  const [, projet, env, ...domaine] = hostname.split('.');
  if (!projet || !env || domaine.length === 0) {
    return `${origin}/api`;
  }
  return `https://gateway.${projet}.${env}.${domaine.join('.')}/backend`;
}

/** Envoie le formulaire de connexion et attend la réponse du backend (l'écran vide alors le mot de passe). */
export async function saisirIdentifiants(page: Page, email: string, motDePasse: string): Promise<void> {
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Mot de passe', { exact: true }).fill(motDePasse);
  const reponse = page.waitForResponse((r) => r.url().endsWith('/auth/connexion') && r.request().method() === 'POST');
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await reponse;
}

/** Connexion complète (email + mot de passe) : l'écran d'accueil du rôle s'ouvre. */
export async function seConnecter(page: Page, email: string, motDePasse = MOT_DE_PASSE): Promise<void> {
  await page.goto('/connexion');
  await saisirIdentifiants(page, email, motDePasse);
  await expect(page).not.toHaveURL(/\/connexion/);
}

/**
 * Crée un nouveau cabinet (US-36) dont Claire est l'administratrice, connectée sur ses dossiers.
 * Renvoie son email (unique : chaque test a son propre cabinet et ses propres dossiers).
 */
export async function nouveauCabinet(page: Page, nomCabinet = 'Cabinet Test'): Promise<string> {
  const siren = String(100_000_000 + Math.floor(Math.random() * 900_000_000));
  const email = `claire.martin+${siren}@cabinet-test.fr`;
  await page.goto('/creer-compte');
  await page.getByLabel('Nom du cabinet').fill(nomCabinet);
  await page.getByLabel('SIREN').fill(siren);
  await page.getByLabel('Prénom').fill('Claire');
  await page.getByLabel('Nom', { exact: true }).fill('Martin');
  await page.getByLabel('Email professionnel').fill(email);
  await page.getByLabel('Mot de passe', { exact: true }).fill(MOT_DE_PASSE_CABINET);
  await page.getByLabel('Nombre de dossiers prévus').fill('120');
  await page.getByLabel(/J'accepte les/).check();
  await page.getByRole('button', { name: 'Créer mon cabinet' }).click();
  await expect(page.getByRole('heading', { name: `${nomCabinet} est prêt` })).toBeVisible();
  await page.getByRole('link', { name: 'Accéder à mon cabinet' }).click();
  await expect(page).toHaveURL(/\/dossiers$/);
  return email;
}

/** US-10 : remplit et envoie le formulaire « Créer un dossier ». */
export async function creerDossier(page: Page, raisonSociale: string, siren: string): Promise<void> {
  await page.goto('/dossiers/nouveau');
  await page.getByLabel('Raison sociale').fill(raisonSociale);
  await page.getByLabel('SIREN').fill(siren);
  await page.getByRole('button', { name: 'Créer', exact: true }).click();
}

/** Ouvre un onglet du dossier ouvert (« Banque », « Écritures », « Balance »...). */
export async function ouvrirOnglet(page: Page, onglet: string): Promise<void> {
  await page.getByRole('tab', { name: onglet, exact: true }).click();
  await expect(page.getByRole('tab', { name: onglet, exact: true })).toHaveAttribute('aria-selected', 'true');
}

/** Informations saisies sur une facture avant sa validation (US-55). */
export interface InformationsFacture {
  typeTiers: 'FOURNISSEUR' | 'CLIENT';
  nomTiers: string;
  numero: string;
  date: string; // aaaa-mm-jj
  ht: string;
  tva: string;
  taux: string;
  ttc: string;
  compte: string;
}

/**
 * Importe une facture dans l'onglet donné du dossier ouvert, saisit ses informations (quel que soit
 * le résultat de la lecture automatique) et la valide : elle passe « Traitée » et son écriture est
 * générée (US-56, US-57). Revient ensuite au dossier.
 */
export async function factureValidee(page: Page, onglet: string, fichier: string, infos: InformationsFacture): Promise<void> {
  await ouvrirOnglet(page, onglet);
  await page.getByLabel('Importer des factures').setInputFiles(fichier);
  const nom = basename(fichier);
  // US-53 RG1 : la liste se met à jour toute seule à la fin de la lecture (réussie ou non).
  await expect(page.getByRole('row').filter({ hasText: nom })).toContainText(/Lue|chouée/, { timeout: 30_000 });
  await page.getByRole('link', { name: nom }).click();
  await page.getByRole('button', { name: 'Vérifier et valider' }).click();
  await page.locator('#champ-TYPE_TIERS').selectOption(infos.typeTiers);
  await page.getByLabel('Nom du tiers').fill(infos.nomTiers);
  await page.getByLabel('Numéro de facture').fill(infos.numero);
  await page.getByLabel("Date d'émission").fill(infos.date);
  await page.getByLabel('Montant HT', { exact: true }).fill(infos.ht);
  await page.getByLabel('Montant TVA', { exact: true }).fill(infos.tva);
  await page.getByLabel('Taux de TVA').fill(infos.taux);
  await page.getByLabel('Montant TTC', { exact: true }).fill(infos.ttc);
  await page.locator('#champ-COMPTE_CONTREPARTIE').selectOption(infos.compte);
  await page.getByRole('button', { name: 'Valider', exact: true }).click();
  await expect(page.getByText('Traitée', { exact: true })).toBeVisible();
  await page.getByRole('link', { name: '← Retour au dossier' }).click();
}

/** Facture EDF d'exemple, saisie et validée : 186,40 € TTC, compte 606, le 12/06/2026. */
export const EDF: InformationsFacture = {
  typeTiers: 'FOURNISSEUR',
  nomTiers: 'EDF',
  numero: 'F-2026-0611',
  date: '2026-06-12',
  ht: '155,33',
  tva: '31,07',
  taux: '20',
  ttc: '186,40',
  compte: '606',
};

/** Facture client d'exemple, saisie et validée : Restaurant Le Fournil, 640,00 € TTC, compte 706. */
export const FOURNIL: InformationsFacture = {
  typeTiers: 'CLIENT',
  nomTiers: 'Restaurant Le Fournil',
  numero: '0042',
  date: '2026-06-20',
  ht: '581,82',
  tva: '58,18',
  taux: '10',
  ttc: '640,00',
  compte: '706',
};
