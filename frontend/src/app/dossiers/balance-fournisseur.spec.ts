import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { BalanceFournisseurComponent, MESSAGE_AUCUNE_ECRITURE } from './balance-fournisseur';
import { BalancesComponent } from './balances';
import { BalanceTiers, csvBalanceTiers, nomFichierCsv, soldeTiers } from './etats.service';

const ESPACE = /\s/g;

// Maquette : EDF payée (solde nul), Moulins Bertrand non payé.
const JUIN: BalanceTiers = {
  periode: '2026-06',
  periodes: [
    { code: '2026-06', libelle: 'Juin 2026' },
    { code: '2026-05', libelle: 'Mai 2026' },
  ],
  dossier: 'boulangerie-dupont',
  racine: '401',
  comptes: [
    {
      compte: '401EDF',
      tiers: 'EDF',
      debit: 186.4,
      credit: 186.4,
      soldeDebiteur: 0,
      soldeCrediteur: 0,
      ecritures: [
        { date: '2026-06-12', piece: 'F-EDF-06', libelle: 'EDF F-EDF-06', debit: 0, credit: 186.4 },
        { date: '2026-06-15', piece: null, libelle: 'Virement EDF', debit: 186.4, credit: 0 },
      ],
    },
    {
      compte: '401MOULINS',
      tiers: 'Moulins Bertrand',
      debit: 0,
      credit: 2450,
      soldeDebiteur: 0,
      soldeCrediteur: 2450,
      ecritures: [{ date: '2026-06-18', piece: '0142', libelle: 'Moulins Bertrand 0142', debit: 0, credit: 2450 }],
    },
  ],
  debit: 186.4,
  credit: 2636.4,
  soldeDebiteur: 0,
  soldeCrediteur: 2450,
};
const URL = '/api/dossiers/2/balance-fournisseur';

function texte(element: Element | null | undefined): string {
  return (element?.textContent ?? '').replace(/\s+/g, ' ').trim();
}

describe('US-59 Consulter la balance fournisseur', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BalanceFournisseurComponent, BalancesComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  async function afficher(balance: BalanceTiers = JUIN) {
    const fixture = TestBed.createComponent(BalanceFournisseurComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne(URL).flush(balance);
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  it('soldes, CSV et nom du fichier', () => {
    expect(soldeTiers(0, 2450).replace(ESPACE, ' ')).toBe('2 450,00 C');
    expect(soldeTiers(186.4, 0)).toBe('186,40 D');
    expect(soldeTiers(0.001, 0)).toBe('0,00');
    expect(csvBalanceTiers(JUIN).split('\r\n')).toEqual([
      'Compte;Tiers;Débit;Crédit;Solde débiteur;Solde créditeur',
      '401EDF;EDF;186,40;186,40;0,00;0,00',
      '401MOULINS;Moulins Bertrand;0,00;2450,00;0,00;2450,00',
      ';Total général;186,40;2636,40;0,00;2450,00',
      '',
    ]);
    expect(nomFichierCsv('balance-fournisseur', 'boulangerie-dupont', '2026-06')).toBe(
      'balance-fournisseur_boulangerie-dupont_2026-06.csv',
    );
  });

  it('RG1, RG2, CA1, CA2 : une ligne par fournisseur, solde C ou nul, total général', async () => {
    const { page } = await afficher();
    expect(texte(page.querySelector('h3'))).toBe('Balance fournisseur · comptes 401');
    const lignes = page.querySelectorAll('.ligne-tiers');
    expect(lignes.length).toBe(2);
    expect([...lignes[0].querySelectorAll('td')].map((td) => texte(td))).toEqual([
      '401EDF',
      'EDF',
      '186,40',
      '186,40',
      '0,00',
    ]);
    expect([...lignes[1].querySelectorAll('td')].map((td) => texte(td).replace(ESPACE, ' '))).toEqual([
      '401MOULINS',
      'Moulins Bertrand',
      '',
      '2 450,00',
      '2 450,00 C',
    ]);
    expect([...(page.querySelector('tfoot tr')?.children ?? [])].map((c) => texte(c).replace(ESPACE, ' '))).toEqual([
      'Total général',
      '186,40',
      '2 636,40',
      '2 450,00 C',
    ]);
  });

  it('RG4 : un clic ouvre puis referme les écritures du fournisseur ; export CSV', async () => {
    const { fixture, page } = await afficher();
    const bouton = page.querySelector<HTMLButtonElement>('.ligne-tiers .lien')!;
    bouton.click();
    await fixture.whenStable();
    expect(bouton.getAttribute('aria-expanded')).toBe('true');
    const ecritures = page.querySelectorAll('.ecriture-tiers');
    expect(ecritures.length).toBe(2);
    expect(texte(ecritures[0])).toContain('12/06/2026');
    expect(texte(ecritures[0])).toContain('F-EDF-06 EDF F-EDF-06');
    bouton.click();
    await fixture.whenStable();
    expect(page.querySelectorAll('.ecriture-tiers').length).toBe(0);

    const creer = vi.spyOn(globalThis.URL, 'createObjectURL').mockReturnValue('blob:x');
    vi.spyOn(globalThis.URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const clic = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    [...page.querySelectorAll<HTMLButtonElement>('button')].find((b) => texte(b) === 'Exporter en CSV')!.click();
    expect(creer).toHaveBeenCalled();
    expect(clic).toHaveBeenCalled();
  });

  it('changer de période ; CA3 : aucune écriture', async () => {
    const { fixture, page } = await afficher();
    const select = page.querySelector<HTMLSelectElement>('#bf-periode')!;
    select.value = '2026-05';
    select.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    http.expectOne(`${URL}?periode=2026-05`).flush({ ...JUIN, periode: '2026-05', comptes: [] });
    await fixture.whenStable();
    expect(texte(page.querySelector('.vide strong'))).toBe(MESSAGE_AUCUNE_ECRITURE);
    expect([...page.querySelectorAll('button')].some((b) => texte(b) === 'Exporter en CSV')).toBe(false);

    const vide = await afficher({ ...JUIN, periode: null, periodes: [], comptes: [] });
    expect(texte(vide.page.querySelector('.vide strong'))).toBe('Aucune écriture sur cette période');
    expect(vide.page.querySelector('#bf-periode')).toBeNull();
  });

  it('service indisponible', async () => {
    const fixture = TestBed.createComponent(BalanceFournisseurComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne(URL).flush(null, { status: 503, statusText: 'Indisponible' });
    await fixture.whenStable();
    expect(texte(fixture.nativeElement.querySelector('[role=alert]'))).toBe(
      'Le service est momentanément indisponible. Réessayez.',
    );
  });

  it('onglet Balance : « Balance générale » par défaut, puis « Balances tiers »', async () => {
    const fixture = TestBed.createComponent(BalancesComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne('/api/dossiers/2/balance').flush(null, { status: 503, statusText: 'Indisponible' });
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const boutons = page.querySelectorAll<HTMLButtonElement>('.choix-balance button');
    expect([...boutons].map((b) => b.getAttribute('aria-pressed'))).toEqual(['true', 'false']);

    boutons[1].click();
    await fixture.whenStable();
    http.expectOne(URL).flush(JUIN);
    await fixture.whenStable();
    expect(boutons[1].getAttribute('aria-pressed')).toBe('true');
    expect(texte(page.querySelector('h3'))).toBe('Balance fournisseur · comptes 401');
  });

  it('US-60 CA1, CA2, CA3 : bascule « Balance client », même période, solde D, export et état vide', async () => {
    const { fixture, page } = await afficher();
    const bascule = () => [...page.querySelectorAll<HTMLButtonElement>('.bascule button')];
    expect(bascule().map((b) => texte(b))).toEqual(['Balance fournisseur', 'Balance client']);
    expect(bascule().map((b) => b.getAttribute('aria-pressed'))).toEqual(['true', 'false']);

    bascule()[1].click();
    await fixture.whenStable();
    http.expectOne('/api/dossiers/2/balance-client?periode=2026-06').flush({
      ...JUIN,
      racine: '411',
      comptes: [
        {
          compte: '411MAIRIE',
          tiers: 'Mairie de Lyon',
          debit: 1440,
          credit: 0,
          soldeDebiteur: 1440,
          soldeCrediteur: 0,
          ecritures: [],
        },
      ],
      debit: 1440,
      credit: 0,
      soldeDebiteur: 1440,
      soldeCrediteur: 0,
    });
    await fixture.whenStable();
    expect(texte(page.querySelector('h3'))).toBe('Balance client · comptes 411');
    expect(bascule().map((b) => b.getAttribute('aria-pressed'))).toEqual(['false', 'true']);
    expect([...page.querySelectorAll('.ligne-tiers td')].map((td) => texte(td).replace(ESPACE, ' '))).toEqual([
      '411MAIRIE',
      'Mairie de Lyon',
      '1 440,00',
      '',
      '1 440,00 D',
    ]);

    const creer = vi.spyOn(globalThis.URL, 'createObjectURL').mockReturnValue('blob:x');
    vi.spyOn(globalThis.URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const lien = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      expect(this.download).toBe('balance-client_boulangerie-dupont_2026-06.csv');
    });
    [...page.querySelectorAll<HTMLButtonElement>('button')].find((b) => texte(b) === 'Exporter en CSV')!.click();
    expect(creer).toHaveBeenCalled();
    expect(lien).toHaveBeenCalled();

    // Un second clic sur le bouton déjà choisi ne recharge rien ; CA3 : client sans écriture.
    bascule()[1].click();
    await fixture.whenStable();
    const select = page.querySelector<HTMLSelectElement>('#bf-periode')!;
    select.value = '2026-05';
    select.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    http.expectOne('/api/dossiers/2/balance-client?periode=2026-05').flush({ ...JUIN, racine: '411', comptes: [] });
    await fixture.whenStable();
    expect(texte(page.querySelector('.vide strong'))).toBe('Aucune écriture sur cette période');
    expect(texte(page.querySelector('.vide .muted'))).toBe("Les comptes 411 apparaissent dès qu'une facture client est validée.");
  });
});
