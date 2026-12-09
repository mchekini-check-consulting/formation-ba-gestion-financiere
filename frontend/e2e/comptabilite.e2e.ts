import { Page, expect, test } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import {
  EDF,
  FACTURE_CLIENT,
  FACTURE_EDF,
  FOURNIL,
  creerDossier,
  factureValidee,
  nouveauCabinet,
  ouvrirOnglet,
} from './outils';

// Comptabilité d'un dossier, de l'écran jusqu'à la base : journal et correction d'une écriture (US-47),
// export FEC (US-40), état de rapprochement bancaire (US-48), balances fournisseur et client (US-59,
// US-60). Chaque test a son propre cabinet et son propre dossier.

/** Nouveau cabinet et nouveau dossier, ouvert. */
async function nouveauDossier(page: Page): Promise<void> {
  await nouveauCabinet(page);
  await creerDossier(page, 'Fleurs Martin EURL', '812345679');
  await expect(page.getByRole('tab', { name: 'Banque' })).toBeVisible();
}

/** Mois (aaaa-mm) d'une opération du bouchon bancaire passée il y a tant de jours. */
function moisIlYa(jours: number): string {
  const date = new Date();
  date.setDate(date.getDate() - jours);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
}

test.describe('Comptabilité d’un dossier', () => {
  // Import, lecture et validation de factures avant le parcours lui-même.
  test.describe.configure({ timeout: 90_000 });

  test('US-47 — journal : écriture de la facture, correction équilibrée, déséquilibre refusé', async ({ page }) => {
    await nouveauDossier(page);
    await factureValidee(page, 'Factures fournisseurs', FACTURE_EDF, EDF);

    // CA1 : l'écriture de la facture validée est au journal, équilibrée.
    await ouvrirOnglet(page, 'Écritures');
    await expect(page.getByRole('heading', { name: 'Écritures' })).toBeVisible();
    const journal = page.getByRole('region', { name: 'Journal' });
    await expect(journal).toContainText('F-2026-0611');
    for (const compte of ['606', '44566', '401']) {
      await expect(journal.locator('.compte', { hasText: compte })).toBeVisible();
    }
    await expect(journal.locator('tfoot')).toContainText(/186,40\s€[\s\S]*186,40\s€/);

    // RG2 : un débit modifié seul déséquilibre l'écriture : refus, rien n'est enregistré.
    await page.getByRole('button', { name: 'Modifier l’écriture F-2026-0611' }).click();
    const debit = page.getByLabel('Débit de la ligne 1');
    const debitInitial = await debit.inputValue();
    await debit.fill('999');
    await expect(page.locator('.panneau').getByRole('alert')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Enregistrer' })).toBeDisabled();

    // CA2, RG4 : libellé corrigé, montants équilibrés : enregistrée, avec l'auteur de la modification.
    await debit.fill(debitInitial);
    await page.getByLabel('Libellé', { exact: true }).fill('Électricité juin 2026');
    await page.getByRole('button', { name: 'Enregistrer' }).click();
    await expect(page.getByRole('status').filter({ hasText: 'Écriture enregistrée' })).toBeVisible();
    await expect(journal).toContainText('Électricité juin 2026');
    await expect(journal.getByText(/Modifiée par Claire Martin le/).first()).toBeVisible();
  });

  test('US-40 — export FEC : fichier téléchargé, rien de nouveau ensuite, écriture figée', async ({ page }) => {
    await nouveauDossier(page);
    await factureValidee(page, 'Factures fournisseurs', FACTURE_EDF, EDF);

    // CA1 : export de la période, fichier téléchargé avec l'écriture de la facture.
    await ouvrirOnglet(page, 'Export FEC');
    await page.locator('#fec-du').fill('2026-06-01');
    await page.locator('#fec-au').fill('2026-06-30');
    const telechargement = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Exporter le FEC' }).click();
    const fichier = await telechargement;
    await expect(page.getByRole('status')).toContainText('1 écriture exportée dans');
    const contenu = await readFile(await fichier.path(), 'utf8');
    expect(contenu).toContain('F-2026-0611');
    expect(contenu).toContain('186,40');

    // CA2 : rien de nouveau depuis le dernier export.
    await page.getByRole('button', { name: 'Exporter le FEC' }).click();
    await expect(page.getByRole('status')).toHaveText('Aucune nouvelle écriture à exporter sur cette période');

    // RG2 : une écriture exportée ne se modifie plus, elle se consulte.
    await ouvrirOnglet(page, 'Écritures');
    await expect(page.getByRole('region', { name: 'Journal' }).getByText('Exportée')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Modifier l’écriture F-2026-0611' })).toHaveCount(0);
    await page.getByRole('button', { name: 'Consulter l’écriture F-2026-0611' }).click();
    await expect(page.getByLabel('Libellé', { exact: true })).toBeDisabled();
  });

  test('US-59, US-60 — balance fournisseur et balance client, écritures d’un tiers au clic', async ({ page }) => {
    await nouveauDossier(page);
    await factureValidee(page, 'Factures fournisseurs', FACTURE_EDF, EDF);
    await factureValidee(page, 'Factures clients', FACTURE_CLIENT, FOURNIL);

    await ouvrirOnglet(page, 'Balance');
    await page.getByRole('button', { name: 'Balances tiers' }).click();

    // US-59 RG1, RG2 : EDF au crédit du 401, solde créditeur.
    await expect(page.getByRole('heading', { name: 'Balance fournisseur · comptes 401' })).toBeVisible();
    const edf = page.locator('tr.ligne-tiers', { hasText: 'EDF' });
    await expect(edf).toContainText('401');
    await expect(edf).toContainText('186,40');
    await expect(edf.locator('td').last()).toContainText('C');
    // RG4 : un clic sur le compte ouvre les écritures du tiers.
    await edf.getByRole('button').click();
    await expect(page.locator('tr.ecriture-tiers')).toContainText('F-2026-0611');

    // US-60 : bascule vers la balance client, Restaurant Le Fournil au débit du 411.
    await page.getByRole('button', { name: 'Balance client', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Balance client · comptes 411' })).toBeVisible();
    const fournil = page.locator('tr.ligne-tiers', { hasText: 'Restaurant Le Fournil' });
    await expect(fournil).toContainText('411');
    await expect(fournil).toContainText('640,00');
    await expect(fournil.locator('td').last()).toContainText('D');
    await expect(page.locator('tr.ligne-tiers', { hasText: 'EDF' })).toHaveCount(0);
  });

  test('US-48 — rapprochement bancaire : écart expliqué, mois rapproché à 0,00 €, puis rouvert', async ({ page }) => {
    await nouveauDossier(page);

    // Prélèvement Orange du bouchon bancaire (il y a 12 jours) validé : une ligne au compte 512.
    await ouvrirOnglet(page, 'Banque');
    await page.getByRole('textbox', { name: 'Période' }).fill(moisIlYa(12));
    const orange = page.getByRole('row', { name: /PRLV SEPA Orange Pro/ });
    await orange.getByRole('button', { name: 'Valider', exact: true }).click();
    await page.getByRole('button', { name: "Valider l'opération" }).click();
    await expect(orange.getByText('Validée', { exact: true })).toBeVisible();

    await ouvrirOnglet(page, 'Rapprochement');
    await expect(page.getByRole('heading', { name: 'Contrôle du relevé bancaire · compte 512' })).toBeVisible();
    const ligne = page.getByRole('row', { name: /PRLV SEPA Orange Pro/ });
    await expect(ligne).toBeVisible();
    await expect(page.locator('.soldes')).toContainText(/54,99\s€/);

    // CA2 : ligne non pointée : elle explique l'écart ; RG4 : bouton inactif tant que l'écart n'est pas nul.
    await page.getByLabel(/^Solde du relevé au/).fill('0');
    await ligne.getByRole('checkbox').uncheck();
    await expect(ligne.getByText('Non pointée')).toBeVisible();
    await expect(page.getByText(/La ligne non pointée explique l'écart : PRLV SEPA Orange Pro/)).toBeVisible();
    await expect(page.getByRole('button', { name: 'Marquer comme rapproché' })).toHaveAttribute('aria-disabled', 'true');

    // CA1 : ligne pointée, solde du relevé égal au 512 : écart nul, mois rapproché.
    await ligne.getByRole('checkbox').check();
    await expect(ligne.getByText('Pointée', { exact: true })).toBeVisible();
    await page.getByLabel(/^Solde du relevé au/).fill('-54,99');
    await expect(page.locator('.ecart')).toContainText(/0,00\s€/);
    await page.getByRole('button', { name: 'Marquer comme rapproché' }).click();
    await expect(page.getByRole('status').filter({ hasText: /est rapproché le .* par Claire Martin/ })).toBeVisible();
    await expect(ligne.getByRole('checkbox')).toBeDisabled();

    // Le rapprochement d'un mois non exporté se rouvre.
    await page.getByRole('button', { name: 'Modifier le rapprochement' }).click();
    await expect(page.getByRole('button', { name: 'Marquer comme rapproché' })).toBeVisible();
    await expect(ligne.getByRole('checkbox')).toBeEnabled();
  });
});
