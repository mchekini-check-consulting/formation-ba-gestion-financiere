import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SessionService } from '../session/session.service';
import {
  Transaction,
  duMois,
  filtrer,
  formaterDate,
  formaterMontant,
  moisCourant,
  totaux,
} from './transaction.service';
import { Rapprochement } from './rapprochement.service';
import { MESSAGE_RAPPROCHEMENT_INDISPONIBLE, TransactionsDossier } from './transactions-dossier';

// CA1 : dossier Boulangerie Dupont, en juin, encaissement CB de 2 400 € et prélèvement EDF de 186,40 €.
const ENCAISSEMENT: Transaction = {
  reference: 'banque-1',
  date: '2026-06-20',
  libelle: 'CB Encaissements caisse',
  tiers: 'Encaissements carte bancaire',
  montant: 2400,
  sens: 'ENTREE',
  source: 'BANQUE',
  validation: null,
};
const EDF: Transaction = {
  reference: 'banque-2',
  date: '2026-06-05',
  libelle: 'PRLV SEPA EDF - Facture électricité juin',
  tiers: 'EDF',
  montant: 186.4,
  sens: 'SORTIE',
  source: 'BANQUE',
  validation: null,
};
const MAI: Transaction = { ...EDF, reference: 'banque-3', date: '2026-05-31', libelle: 'PRLV SEPA EDF - mai', montant: 170 };

/** Espaces insécables du format français -> espaces simples, pour comparer les textes. */
function texte(element: Element | null | undefined): string {
  return element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
}

describe('US-45 Transactions entrées et sorties d’un dossier', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [TransactionsDossier],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(SessionService).ouvrir({ jeton: 'jeton', role: 'COLLABORATEUR', nomAffiche: 'Lucie Bernard' });
  });

  afterEach(() => {
    // US-25 : propositions de rapprochement non utilisées par le test.
    http.match('/api/dossiers/42/rapprochements').forEach((r) => r.flush([]));
    http.verify();
  });

  async function afficher(transactions: Transaction[]) {
    const fixture: ComponentFixture<TransactionsDossier> = TestBed.createComponent(TransactionsDossier);
    fixture.componentRef.setInput('dossierId', 42);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Chargement…');
    http.expectOne('/api/dossiers/42/transactions').flush(transactions);
    await fixture.whenStable();
    return { fixture, page };
  }

  async function choisirMois(fixture: ComponentFixture<TransactionsDossier>, page: HTMLElement, mois: string) {
    const champ = page.querySelector<HTMLInputElement>('input.mois');
    if (champ) {
      champ.value = mois;
      champ.dispatchEvent(new Event('change'));
    }
    await fixture.whenStable();
  }

  async function chercher(fixture: ComponentFixture<TransactionsDossier>, page: HTMLElement, recherche: string) {
    const champ = page.querySelector<HTMLInputElement>('input.recherche');
    if (champ) {
      champ.value = recherche;
      champ.dispatchEvent(new Event('input'));
    }
    await fixture.whenStable();
  }

  async function filtreSens(fixture: ComponentFixture<TransactionsDossier>, page: HTMLElement, libelle: string) {
    Array.from(page.querySelectorAll<HTMLButtonElement>('.filtre'))
      .find((b) => b.textContent?.trim() === libelle)
      ?.click();
    await fixture.whenStable();
  }

  function lignes(page: HTMLElement) {
    return Array.from(page.querySelectorAll('tbody tr')).map((tr) => Array.from(tr.querySelectorAll('td')).map(texte));
  }

  function totauxAffiches(page: HTMLElement) {
    return Array.from(page.querySelectorAll('.total')).map(
      (total) => `${texte(total.querySelector('dt'))} ${texte(total.querySelector('dd'))}`,
    );
  }

  it('CA1 et RG1 : date, libellé, tiers, montant et sens, avec les totaux de juin', async () => {
    const { fixture, page } = await afficher([ENCAISSEMENT, EDF, MAI]);
    await choisirMois(fixture, page, '2026-06');
    expect(lignes(page)).toEqual([
      ['20/06/2026', 'CB Encaissements caisse', 'Encaissements carte bancaire', '2 400,00 €', 'Entrée', '', 'Valider'],
      ['05/06/2026', 'PRLV SEPA EDF - Facture électricité juin', 'EDF', '186,40 €', 'Sortie', '', 'Valider'],
    ]);
    // Entrée en vert, Sortie en rouge.
    const [entree, sortie] = Array.from(page.querySelectorAll('tbody tr'));
    expect(entree.classList).toContain('entree');
    expect(sortie.classList).toContain('sortie');
    expect(totauxAffiches(page)).toEqual(['Entrées 2 400,00 €', 'Sorties 186,40 €', 'Solde 2 213,60 €']);
    expect(page.querySelector('.demonstration')).toBeNull();
  });

  it('CA2 : filtre « Sorties », les totaux restent ceux de la période', async () => {
    const { fixture, page } = await afficher([ENCAISSEMENT, EDF]);
    await choisirMois(fixture, page, '2026-06');
    await filtreSens(fixture, page, 'Sorties');
    expect(lignes(page).map((l) => l[1])).toEqual(['PRLV SEPA EDF - Facture électricité juin']);
    expect(page.querySelector('.filtre[aria-pressed=true]')?.textContent?.trim()).toBe('Sorties');
    expect(totauxAffiches(page)).toEqual(['Entrées 2 400,00 €', 'Sorties 186,40 €', 'Solde 2 213,60 €']);

    await filtreSens(fixture, page, 'Entrées');
    expect(lignes(page).map((l) => l[1])).toEqual(['CB Encaissements caisse']);
    await filtreSens(fixture, page, 'Toutes');
    expect(lignes(page)).toHaveLength(2);
  });

  it('RG2 : recherche dans le libellé, sans tenir compte des majuscules ni des accents', async () => {
    const { fixture, page } = await afficher([ENCAISSEMENT, EDF]);
    await choisirMois(fixture, page, '2026-06');
    await chercher(fixture, page, 'electricite');
    expect(lignes(page).map((l) => l[2])).toEqual(['EDF']);
    await chercher(fixture, page, 'introuvable');
    expect(page.querySelector('.vide')?.textContent).toBe('Aucune transaction sur cette période');
  });

  it('CA3 : aucune transaction en juillet, totaux à 0,00 €', async () => {
    const { fixture, page } = await afficher([ENCAISSEMENT, EDF]);
    await choisirMois(fixture, page, '2026-07');
    expect(page.querySelector('.vide')?.textContent).toBe('Aucune transaction sur cette période');
    expect(page.querySelector('table')).toBeNull();
    expect(totauxAffiches(page)).toEqual(['Entrées 0,00 €', 'Sorties 0,00 €', 'Solde 0,00 €']);
  });

  it('RG2 : mois en cours par défaut ; champ effacé = retour au mois en cours ; bouchon signalé', async () => {
    const aujourdhui = `${moisCourant()}-01`;
    const { fixture, page } = await afficher([{ ...EDF, date: aujourdhui, source: 'BOUCHON' }, MAI]);
    expect(page.querySelector<HTMLInputElement>('input.mois')?.value).toBe(moisCourant());
    expect(lignes(page)).toHaveLength(1);
    expect(page.querySelector('.total--solde')?.classList).toContain('negatif');
    expect(page.querySelector('.demonstration')?.textContent).toContain('démonstration');

    await choisirMois(fixture, page, '2026-05');
    expect(lignes(page).map((l) => l[1])).toEqual(['PRLV SEPA EDF - mai']);
    await choisirMois(fixture, page, '');
    expect(page.querySelector<HTMLInputElement>('input.mois')?.value).toBe(moisCourant());
    expect(lignes(page)).toHaveLength(1);
  });

  it('service indisponible', async () => {
    const fixture = TestBed.createComponent(TransactionsDossier);
    fixture.componentRef.setInput('dossierId', 42);
    await fixture.whenStable();
    http.expectOne('/api/dossiers/42/transactions').flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('[role=alert]')?.textContent).toContain('momentanément indisponible');
  });

  it('règles de calcul et de format', () => {
    expect(moisCourant(new Date('2026-06-30T22:30:00Z'))).toBe('2026-07');
    expect(duMois([ENCAISSEMENT, MAI], '2026-05')).toEqual([MAI]);
    expect(filtrer([ENCAISSEMENT, EDF], 'TOUTES', '  ')).toHaveLength(2);
    // Centimes : 0,10 + 0,20 donne bien 0,30.
    expect(totaux([{ ...ENCAISSEMENT, montant: 0.1 }, { ...ENCAISSEMENT, montant: 0.2 }]).entrees).toBe(0.3);
    expect(totaux([EDF])).toEqual({ entrees: 0, sorties: 186.4, solde: -186.4 });
    expect(formaterMontant(2213.6).replace(/\s+/g, ' ')).toBe('2 213,60 €');
    expect(formaterDate('2026-06-05')).toBe('05/06/2026');
  });
});

describe('US-30 Générer les écritures comptables des opérations bancaires', () => {
  let http: HttpTestingController;
  const PLAN = {
    comptes: [
      { numero: '607', libelle: 'Achats de marchandises', sousCompte: false, actif: true },
      { numero: '627', libelle: 'Services bancaires', sousCompte: false, actif: true },
      { numero: '707', libelle: 'Ventes de marchandises', sousCompte: false, actif: true },
      { numero: '6061', libelle: 'Ancien compte', sousCompte: true, actif: false },
    ],
    parDefaut: [
      { code: 'ACHAT', libelle: 'Achat', numero: '607' },
      { code: 'VENTE', libelle: 'Vente', numero: '707' },
      { code: 'FRAIS_BANCAIRES', libelle: 'Frais bancaires', numero: '627' },
      { code: 'BANQUE', libelle: 'Banque', numero: '512' },
    ],
  };
  const VALIDEE: Transaction = {
    ...EDF,
    validation: {
      categorie: 'ACHAT',
      numeroCompte: '607',
      tauxTva: 20,
      valideePar: 'Lucie Bernard',
      valideeLe: '2026-11-27T09:00:00Z',
      ecriture: {
        journal: 'BQ',
        date: '2026-06-05',
        libelle: 'PRLV SEPA EDF - Facture électricité juin',
        genereeLe: '2026-11-27T09:00:00Z',
        genereePar: 'Lucie Bernard',
        exportee: false,
        aJour: true,
        modifieeLe: null,
        modifieePar: null,
        lignes: [
          { numeroCompte: '607', libelleCompte: 'Achats de marchandises', libelle: 'PRLV SEPA EDF', debit: 155.33, credit: 0 },
          { numeroCompte: '44566', libelleCompte: null, libelle: 'PRLV SEPA EDF – TVA 20 %', debit: 31.07, credit: 0 },
          { numeroCompte: '512', libelleCompte: 'Banque', libelle: 'PRLV SEPA EDF', debit: 0, credit: 186.4 },
        ],
        totalDebit: 186.4,
        totalCredit: 186.4,
      },
    },
  };
  const URL_VALIDATION = '/api/dossiers/42/transactions/banque-2/validation';

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [TransactionsDossier],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(SessionService).ouvrir({ jeton: 'jeton', role: 'COLLABORATEUR', nomAffiche: 'Lucie Bernard' });
  });

  afterEach(() => {
    // US-25 : propositions de rapprochement non utilisées par le test.
    http.match('/api/dossiers/42/rapprochements').forEach((r) => r.flush([]));
    http.verify();
  });

  async function afficher(transactions: Transaction[]) {
    const fixture = TestBed.createComponent(TransactionsDossier);
    fixture.componentRef.setInput('dossierId', 42);
    await fixture.whenStable();
    http.expectOne('/api/dossiers/42/transactions').flush(transactions);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const mois = page.querySelector<HTMLInputElement>('input.mois');
    if (mois) {
      mois.value = '2026-06';
      mois.dispatchEvent(new Event('change'));
    }
    await fixture.whenStable();
    return { fixture, page };
  }

  function bouton(page: HTMLElement, libelle: string): HTMLButtonElement | undefined {
    return Array.from(page.querySelectorAll<HTMLButtonElement>('button')).find((b) => texte(b) === libelle);
  }

  async function ouvrirFormulaire(fixture: ComponentFixture<TransactionsDossier>, page: HTMLElement) {
    page.querySelectorAll<HTMLButtonElement>('tbody tr')[0].querySelector<HTMLButtonElement>('.bouton-valider')?.click();
    await fixture.whenStable();
    http.expectOne('/api/dossiers/42/plan-comptable').flush(PLAN);
    await fixture.whenStable();
  }

  it('CA1, RG1 : « Valider » en Achat avec le 607, puis écriture 607 / 44566 / 512 affichée', async () => {
    const { fixture, page } = await afficher([EDF]);
    await ouvrirFormulaire(fixture, page);

    // Sortie d'argent : « Achat », son compte par défaut 607 et 20 % proposés ; Banque n'est pas une catégorie.
    const [categorie, compte, taux] = Array.from(page.querySelectorAll<HTMLSelectElement>('form select'));
    expect(categorie.value).toBe('ACHAT');
    expect(Array.from(categorie.options).map((o) => texte(o))).toEqual(['Achat', 'Vente', 'Frais bancaires']);
    expect(compte.value).toBe('607');
    // Compte désactivé du plan non proposé.
    expect(Array.from(compte.options).map((o) => o.value)).toEqual(['607', '627', '707']);
    expect(texte(taux.selectedOptions[0])).toBe('20 %');

    bouton(page, "Valider l'opération")?.click();
    await fixture.whenStable();
    const requete = http.expectOne(URL_VALIDATION);
    expect(requete.request.method).toBe('POST');
    expect(requete.request.body).toEqual({ categorie: 'ACHAT', numeroCompte: '607', tauxTva: 20 });
    requete.flush(VALIDEE);
    await fixture.whenStable();

    expect(texte(page.querySelector('.validee'))).toBe('Validée');
    expect(page.querySelector('form')).toBeNull();
    expect(texte(page.querySelector('.ecriture'))).toContain('Achat · compte 607 · TVA 20 % · validée par Lucie Bernard');
    expect(texte(page.querySelector('.ecriture'))).toContain('Journal de banque (BQ)');
    const lignes = Array.from(page.querySelectorAll('.lignes-ecriture tbody tr')).map((tr) =>
      Array.from(tr.querySelectorAll('td')).map((td) => texte(td)),
    );
    expect(lignes).toEqual([
      ['607 Achats de marchandises', 'PRLV SEPA EDF', '155,33 €', ''],
      ['44566', 'PRLV SEPA EDF – TVA 20 %', '31,07 €', ''],
      ['512 Banque', 'PRLV SEPA EDF', '', '186,40 €'],
    ]);
    // RG2 : totaux égaux.
    expect(texte(page.querySelector('.lignes-ecriture tfoot tr'))).toBe('Total186,40 €186,40 €');
  });

  it('catégorie changée : compte et taux par défaut ; refus du backend affiché ; « Annuler »', async () => {
    const { fixture, page } = await afficher([EDF]);
    await ouvrirFormulaire(fixture, page);
    const categorie = page.querySelector<HTMLSelectElement>('form select');
    if (categorie) {
      categorie.value = 'FRAIS_BANCAIRES';
      categorie.dispatchEvent(new Event('change'));
    }
    await fixture.whenStable();
    await fixture.whenStable();
    const [, compte, taux] = Array.from(page.querySelectorAll<HTMLSelectElement>('form select'));
    expect(compte.value).toBe('627');
    expect(texte(taux.selectedOptions[0])).toBe('0 %');

    page.querySelector<HTMLButtonElement>('form button[type=submit]')?.click();
    await fixture.whenStable();
    http
      .expectOne(URL_VALIDATION)
      .flush({ message: 'Le compte 627 n’est pas dans le plan comptable du dossier' }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(texte(page.querySelector('form [role=alert]'))).toBe('Le compte 627 n’est pas dans le plan comptable du dossier');

    page.querySelector<HTMLButtonElement>('form button[type=submit]')?.click();
    await fixture.whenStable();
    http.expectOne(URL_VALIDATION).flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    expect(texte(page.querySelector('form [role=alert]'))).toContain('momentanément indisponible');

    bouton(page, 'Annuler')?.click();
    await fixture.whenStable();
    expect(page.querySelector('form')).toBeNull();
  });

  it('opération déjà validée : « Validée », plus de « Valider », écriture repliable', async () => {
    const { fixture, page } = await afficher([VALIDEE]);
    expect(texte(page.querySelector('.validee'))).toBe('Validée');
    expect(page.querySelector('.bouton-valider')).toBeNull();
    expect(page.querySelector('.ecriture')).toBeNull();

    bouton(page, 'Écriture')?.click();
    await fixture.whenStable();
    expect(page.querySelector('.ecriture')).not.toBeNull();
    bouton(page, 'Écriture')?.click();
    await fixture.whenStable();
    expect(page.querySelector('.ecriture')).toBeNull();
  });

  it('entrée d’argent : « Vente » proposée ; plan indisponible : catégories par défaut, compte à saisir', async () => {
    const { fixture, page } = await afficher([ENCAISSEMENT]);
    page.querySelector<HTMLButtonElement>('.bouton-valider')?.click();
    await fixture.whenStable();
    http.expectOne('/api/dossiers/42/plan-comptable').flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    expect(page.querySelector<HTMLSelectElement>('form select')?.value).toBe('VENTE');
    expect(page.querySelector<HTMLInputElement>('input.compte')?.value).toBe('707');
  });
});

describe('US-25 Rapprocher les opérations avec les factures (onglet Banque)', () => {
  let http: HttpTestingController;
  const PAIEMENT: Transaction = { ...EDF, reference: 'banque-4', libelle: 'CB Materiel cuisine', tiers: 'Cuisine Pro', montant: 349 };
  const FACTURE_EDF = {
    id: 7,
    sens: 'ACHAT' as const,
    nomFichier: 'edf.pdf',
    numeroFacture: 'FA-2026-06',
    nomTiers: 'EDF',
    dateEmission: '2026-06-01',
    montantTtc: 186.4,
  };
  // CA1 : EDF « Rapprochée » ; CA2 : écart de 20 € « À vérifier » ; CA3 : « Justificatif manquant ».
  const PROPOSITIONS: Rapprochement[] = [
    { reference: 'banque-2', statut: 'RAPPROCHEE', motif: null, ecart: 0, facture: FACTURE_EDF, validation: null },
    {
      reference: 'banque-1',
      statut: 'A_VERIFIER',
      motif: 'ECART_MONTANT',
      ecart: 20,
      facture: { ...FACTURE_EDF, id: 8, sens: 'VENTE', numeroFacture: 'F-107', nomTiers: null, nomFichier: 'f107.pdf' },
      validation: null,
    },
    { reference: 'banque-4', statut: 'JUSTIFICATIF_MANQUANT', motif: null, ecart: null, facture: null, validation: null },
  ];
  const VALIDATION = { validePar: 'Lucie Bernard', valideLe: '2026-06-21T09:00:00Z' };

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [TransactionsDossier],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(SessionService).ouvrir({ jeton: 'jeton', role: 'COLLABORATEUR', nomAffiche: 'Lucie Bernard' });
  });

  afterEach(() => http.verify());

  async function afficher(rapprochements: Rapprochement[] | 'erreur' = PROPOSITIONS) {
    const fixture = TestBed.createComponent(TransactionsDossier);
    fixture.componentRef.setInput('dossierId', 42);
    await fixture.whenStable();
    http.expectOne('/api/dossiers/42/transactions').flush([ENCAISSEMENT, EDF, PAIEMENT]);
    const propositions = http.expectOne('/api/dossiers/42/rapprochements');
    if (rapprochements === 'erreur') {
      propositions.flush(null, { status: 503, statusText: 'Unavailable' });
    } else {
      propositions.flush(rapprochements);
    }
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const mois = page.querySelector<HTMLInputElement>('input.mois');
    if (mois) {
      mois.value = '2026-06';
      mois.dispatchEvent(new Event('change'));
    }
    await fixture.whenStable();
    return { fixture, page };
  }

  function cellules(page: HTMLElement): string[] {
    // Statut, facture, motif et action sont affichés les uns sous les autres : un espace entre chacun.
    return Array.from(page.querySelectorAll('tbody td.rapprochement')).map((td) =>
      Array.from(td.children).map(texte).filter(Boolean).join(' '),
    );
  }

  function boutonGroupe(page: HTMLElement): HTMLButtonElement {
    return page.querySelector<HTMLButtonElement>('.valider-rapprochees') as HTMLButtonElement;
  }

  it('RG1, RG2 : statut, facture proposée et écart de chaque opération ; compteurs de la période', async () => {
    const { page } = await afficher();

    expect(cellules(page)).toEqual([
      'À vérifier F-107 Écart de 20 € Valider le rapprochement',
      'Rapprochée FA-2026-06 · EDF Valider le rapprochement',
      'Justificatif manquant',
    ]);
    const lien = page.querySelector<HTMLAnchorElement>('td.rapprochement a.facture');
    expect(lien?.getAttribute('href')).toBe('/dossiers/42/factures/8');
    expect(Array.from(page.querySelectorAll('.compteurs li')).map(texte)).toEqual([
      'Rapprochée : 1',
      'À vérifier : 1',
      'Justificatif manquant : 1',
    ]);
    expect(texte(boutonGroupe(page))).toBe('Valider les rapprochées (1)');
    expect(boutonGroupe(page).disabled).toBe(false);
  });

  it('RG3 : « Valider les rapprochées » valide d’un coup toutes les lignes « Rapprochée »', async () => {
    const { fixture, page } = await afficher();

    boutonGroupe(page).click();
    await fixture.whenStable();
    const requete = http.expectOne('/api/dossiers/42/rapprochements/validation');
    expect(requete.request.method).toBe('POST');
    requete.flush({
      nombre: 1,
      rapprochements: [{ ...PROPOSITIONS[0], validation: VALIDATION }, PROPOSITIONS[1], PROPOSITIONS[2]],
    });
    await fixture.whenStable();

    expect(texte(page.querySelector('.rapprochement-entete .information'))).toBe('1 rapprochement validé');
    expect(cellules(page)[1]).toBe('Rapprochée FA-2026-06 · EDF Validé par Lucie Bernard');
    expect(texte(boutonGroupe(page))).toBe('Valider les rapprochées (0)');
    expect(boutonGroupe(page).disabled).toBe(true);
  });

  it('RG3 : la comptable valide une ligne « À vérifier » après contrôle', async () => {
    const { fixture, page } = await afficher();

    page.querySelector<HTMLButtonElement>('td.rapprochement .lien')?.click();
    await fixture.whenStable();
    const requete = http.expectOne('/api/dossiers/42/rapprochements/banque-1/validation');
    expect(requete.request.method).toBe('POST');
    requete.flush({ ...PROPOSITIONS[1], statut: 'RAPPROCHEE', motif: null, validation: VALIDATION });
    await fixture.whenStable();

    expect(cellules(page)[0]).toBe('Rapprochée F-107 Écart de 20 € Validé par Lucie Bernard');
  });

  it('RG3 : refus du backend affiché, ou service indisponible', async () => {
    const { fixture, page } = await afficher();

    page.querySelector<HTMLButtonElement>('td.rapprochement .lien')?.click();
    await fixture.whenStable();
    http
      .expectOne('/api/dossiers/42/rapprochements/banque-1/validation')
      .flush({ message: 'Rapprochement déjà validé' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(texte(page.querySelector('.rapprochement-entete .information'))).toBe('Rapprochement déjà validé');

    boutonGroupe(page).click();
    await fixture.whenStable();
    http.expectOne('/api/dossiers/42/rapprochements/validation').flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    expect(texte(page.querySelector('.rapprochement-entete .information'))).toContain('momentanément indisponible');
  });

  it('propositions indisponibles : l’onglet Banque reste utilisable', async () => {
    const { page } = await afficher('erreur');

    expect(texte(page.querySelector('.rapprochement-entete'))).toBe(MESSAGE_RAPPROCHEMENT_INDISPONIBLE);
    expect(page.querySelectorAll('tbody tr')).toHaveLength(3);
    expect(cellules(page)).toEqual(['', '', '']);
  });
});
