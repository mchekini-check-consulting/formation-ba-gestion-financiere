import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  Transaction,
  duMois,
  formaterMontant,
  moisCourant,
  totaux,
} from '../dossiers/transaction.service';
import { SessionService } from '../session/session.service';
import { EspaceClientService } from './espace-client.service';
import { GraphiquesClient, MESSAGE_GRAPHIQUES_INDISPONIBLES } from './graphiques-client';
import {
  AUTRES,
  MESSAGE_AUCUNE_SORTIE,
  MESSAGE_AUCUNE_TRANSACTION,
  SANS_TIERS,
  clePeriode,
  dernieresPeriodes,
  libellePeriode,
  parPeriode,
  repartitionSorties,
} from './graphiques';

const URL = '/api/espace-client/transactions';

function transaction(
  reference: string,
  date: string,
  tiers: string,
  montant: number,
  sens: Transaction['sens'],
) {
  return {
    reference,
    date,
    libelle: `Opération ${tiers}`,
    tiers,
    montant,
    sens,
    source: 'BOUCHON',
    validation: null,
  } satisfies Transaction;
}

function texte(element: Element | null | undefined): string {
  return element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
}

/** Montant tel que lu par texte() : espaces insécables remplacés par des espaces simples. */
function euros(montant: number): string {
  return formaterMontant(montant).replace(/\s+/g, ' ');
}

describe('US-62 Calcul des graphiques', () => {
  it('RG1, RG3 : clé de la période d’une date (mois, trimestre, année)', () => {
    expect(clePeriode('2026-06-12', 'MOIS')).toBe('2026-06');
    expect(clePeriode('2026-06-12', 'TRIMESTRE')).toBe('2026-T2');
    expect(clePeriode('2026-12-31', 'TRIMESTRE')).toBe('2026-T4');
    expect(clePeriode('2026-01-01', 'TRIMESTRE')).toBe('2026-T1');
    expect(clePeriode('2026-06-12', 'ANNEE')).toBe('2026');
  });

  it('RG1 : les 6 dernières périodes, la plus ancienne d’abord, y compris à cheval sur deux années', () => {
    expect(dernieresPeriodes('2026-02', 'MOIS')).toEqual([
      '2025-09',
      '2025-10',
      '2025-11',
      '2025-12',
      '2026-01',
      '2026-02',
    ]);
    expect(dernieresPeriodes('2026-02', 'TRIMESTRE')).toEqual([
      '2024-T4',
      '2025-T1',
      '2025-T2',
      '2025-T3',
      '2025-T4',
      '2026-T1',
    ]);
    expect(dernieresPeriodes('2026-02', 'ANNEE')).toEqual([
      '2021',
      '2022',
      '2023',
      '2024',
      '2025',
      '2026',
    ]);
  });

  it('libellés : « juin 2026 », « T2 2026 », « 2026 »', () => {
    expect(libellePeriode('2026-06')).toBe('juin 2026');
    expect(libellePeriode('2026-01')).toBe('janv. 2026');
    expect(libellePeriode('2026-T2')).toBe('T2 2026');
    expect(libellePeriode('2026')).toBe('2026');
  });

  it('CA1, CA2, RG3 : totaux par mois puis par trimestre, égaux à ceux de la liste (US-61)', () => {
    const liste = [
      transaction('T1', '2026-06-12', 'Durand', 2400, 'ENTREE'),
      transaction('T2', '2026-06-05', 'EDF', 186.4, 'SORTIE'),
      transaction('T3', '2026-05-28', 'Leroy', 90.1, 'ENTREE'),
      transaction('T4', '2026-04-02', 'SCI', 800, 'SORTIE'),
      transaction('T5', '2025-12-30', 'Ancien', 5, 'ENTREE'),
    ];

    const mois = parPeriode(liste, '2026-06', 'MOIS');
    expect(mois.map((p) => p.cle)).toEqual([
      '2026-01',
      '2026-02',
      '2026-03',
      '2026-04',
      '2026-05',
      '2026-06',
    ]);
    expect(mois[5]).toEqual({
      cle: '2026-06',
      libelle: 'juin 2026',
      nombre: 2,
      totaux: { entrees: 2400, sorties: 186.4, solde: 2213.6 },
    });
    expect(mois[5].totaux).toEqual(totaux(duMois(liste, '2026-06')));

    const trimestres = parPeriode(liste, '2026-06', 'TRIMESTRE');
    expect(trimestres[5].cle).toBe('2026-T2');
    expect(trimestres[5].totaux).toEqual(totaux(liste.slice(0, 4)));
    expect(trimestres[3]).toMatchObject({ cle: '2025-T4', totaux: totaux([liste[4]]) });
  });

  it('RG2 : sorties par tiers, les 5 plus gros puis « Autres » ; tiers vide -> « Sans tiers »', () => {
    const sorties = [
      ['A', 500],
      ['B', 200],
      ['C', 100],
      ['D', 80],
      ['E', 70],
      ['F', 30],
      ['', 20],
    ].map(([tiers, montant], i) =>
      transaction(`S${i}`, '2026-06-10', String(tiers), Number(montant), 'SORTIE'),
    );
    const liste = [
      ...sorties,
      transaction('S9', '2026-06-11', 'A', 0.1, 'SORTIE'),
      transaction('E1', '2026-06-01', 'Client', 9999, 'ENTREE'),
      transaction('M1', '2026-05-01', 'B', 9999, 'SORTIE'),
    ];

    expect(repartitionSorties(liste, '2026-06', 'MOIS')).toEqual([
      { tiers: 'A', montant: 500.1, part: 50 },
      { tiers: 'B', montant: 200, part: 20 },
      { tiers: 'C', montant: 100, part: 10 },
      { tiers: 'D', montant: 80, part: 8 },
      { tiers: 'E', montant: 70, part: 7 },
      { tiers: AUTRES, montant: 50, part: 5 },
    ]);
    expect(repartitionSorties(liste.slice(6, 7), '2026-06', 'MOIS')).toEqual([
      { tiers: SANS_TIERS, montant: 20, part: 100 },
    ]);
    expect(repartitionSorties(liste, '2026-03', 'MOIS')).toEqual([]);
  });
});

describe('US-62 Graphiques de l’espace client', () => {
  let http: HttpTestingController;
  const [, , , , moisPrecedent, ceMois] = dernieresPeriodes(moisCourant(), 'MOIS');
  // CA1 : 2 400 € d'entrées et 186,40 € de sorties sur le mois en cours.
  const ENCAISSEMENT = transaction('T1', `${ceMois}-02`, 'Durand', 2400, 'ENTREE');
  const EDF = transaction('T2', `${ceMois}-01`, 'EDF', 186.4, 'SORTIE');
  const LOYER = transaction('T3', `${moisPrecedent}-03`, 'SCI du Port', 800, 'SORTIE');

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [GraphiquesClient],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(SessionService).ouvrir({
      jeton: 'jeton',
      role: 'DIRIGEANT',
      nomAffiche: 'Sophie Martin',
    });
  });

  afterEach(() => http.verify());

  async function ouvrir(transactions: Transaction[] = [ENCAISSEMENT, EDF, LOYER]) {
    const fixture = TestBed.createComponent(GraphiquesClient);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Chargement…');
    http.expectOne(URL).flush(transactions);
    await fixture.whenStable();
    return { fixture, page };
  }

  const colonnes = (page: HTMLElement) =>
    Array.from(page.querySelectorAll<HTMLButtonElement>('.colonne'));
  const infobulles = (colonne: Element) =>
    Array.from(colonne.querySelectorAll('.infobulle')).map(texte);
  const repartition = (page: HTMLElement) =>
    Array.from(page.querySelectorAll('.repartition li')).map((li) =>
      Array.from(li.children).map(texte).filter(Boolean).join(' '),
    );

  it('CA1, RG1, RG4 : barres du mois avec montants exacts au survol, légende écrite ; répartition par tiers', async () => {
    const { page } = await ouvrir();

    const liste = colonnes(page);
    expect(liste).toHaveLength(6);
    const derniere = liste[5];
    expect(texte(derniere.querySelector('.colonne__libelle'))).toBe(libellePeriode(ceMois));
    expect(infobulles(derniere)).toEqual([`Entrées ${euros(2400)}`, `Sorties ${euros(186.4)}`]);
    expect(derniere.getAttribute('aria-label')).toBe(
      `${libellePeriode(ceMois)} : entrées ${formaterMontant(2400)}, sorties ${formaterMontant(186.4)}`,
    );
    expect(derniere.getAttribute('aria-pressed')).toBe('true');
    // La plus haute barre sert d'échelle ; une période sans montant n'a pas de barre.
    expect(derniere.querySelector<HTMLElement>('.barre--entree')?.style.height).toBe('100%');
    expect(liste[0].querySelector<HTMLElement>('.barre--entree')?.style.height).toBe('0%');
    expect(Array.from(page.querySelectorAll('.legende__item')).map(texte)).toEqual([
      'Entrées',
      'Sorties',
    ]);

    expect(texte(page.querySelector('figure:last-of-type figcaption'))).toBe(
      `Sorties de ${libellePeriode(ceMois)} par tiers`,
    );
    expect(repartition(page)).toEqual([`EDF ${euros(186.4)} 100 %`]);
  });

  it('RG2 : un clic sur une autre colonne affiche ses sorties ; sans sortie -> message', async () => {
    const { fixture, page } = await ouvrir([ENCAISSEMENT, LOYER]);
    expect(texte(page.querySelector('figure:last-of-type .vide'))).toBe(MESSAGE_AUCUNE_SORTIE);

    colonnes(page)[4].click();
    await fixture.whenStable();
    expect(colonnes(page)[4].getAttribute('aria-pressed')).toBe('true');
    expect(texte(page.querySelector('figure:last-of-type figcaption'))).toBe(
      `Sorties de ${libellePeriode(moisPrecedent)} par tiers`,
    );
    expect(repartition(page)).toEqual([`SCI du Port ${euros(800)} 100 %`]);
  });

  it('CA2, RG3 : « Trimestre » recalcule les totaux par trimestre, égaux à ceux de la liste', async () => {
    const { fixture, page } = await ouvrir();
    const trimestre = Array.from(page.querySelectorAll<HTMLButtonElement>('.granularite')).find(
      (b) => texte(b) === 'Trimestre',
    );
    trimestre?.click();
    await fixture.whenStable();

    expect(trimestre?.getAttribute('aria-pressed')).toBe('true');
    expect(texte(page.querySelector('figcaption'))).toBe('Par trimestre');
    const periodes = parPeriode([ENCAISSEMENT, EDF, LOYER], moisCourant(), 'TRIMESTRE');
    const derniere = colonnes(page)[5];
    expect(texte(derniere.querySelector('.colonne__libelle'))).toBe(periodes[5].libelle);
    expect(infobulles(derniere)).toEqual([
      `Entrées ${euros(periodes[5].totaux.entrees)}`,
      `Sorties ${euros(periodes[5].totaux.sorties)}`,
    ]);

    const annee = Array.from(page.querySelectorAll<HTMLButtonElement>('.granularite')).find(
      (b) => texte(b) === 'Année',
    );
    annee?.click();
    await fixture.whenStable();
    expect(texte(page.querySelector('figcaption'))).toBe('Par année');
    expect(texte(colonnes(page)[5].querySelector('.colonne__libelle'))).toBe(
      moisCourant().slice(0, 4),
    );
  });

  it('CA3, RG5 : aucune transaction -> message à la place des graphiques', async () => {
    const { page } = await ouvrir([]);

    expect(texte(page.querySelector('.vide'))).toBe(MESSAGE_AUCUNE_TRANSACTION);
    expect(page.querySelector('.barres')).toBeNull();
  });

  it('erreur du serveur -> message, sans bloquer le reste de la page', async () => {
    const fixture = TestBed.createComponent(GraphiquesClient);
    await fixture.whenStable();
    http.expectOne(URL).flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();

    expect(texte(fixture.nativeElement.querySelector('.alerte'))).toBe(
      MESSAGE_GRAPHIQUES_INDISPONIBLES,
    );
  });

  it('US-17 : changer d’entreprise recharge les graphiques ; une réponse en retard est ignorée', async () => {
    const service = TestBed.inject(EspaceClientService);
    service.entreprise.set(43);
    const fixture = TestBed.createComponent(GraphiquesClient);
    await fixture.whenStable();
    const premiere = http.expectOne(`${URL}?entreprise=43`);

    service.entreprise.set(42);
    await fixture.whenStable();
    premiere.flush([ENCAISSEMENT]);
    http.expectOne(`${URL}?entreprise=42`).flush([]);
    await fixture.whenStable();

    expect(texte(fixture.nativeElement.querySelector('.vide'))).toBe(MESSAGE_AUCUNE_TRANSACTION);
  });
});
