import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { BalanceGeneraleComponent, MESSAGE_EQUILIBREE, messageEcart } from './balance-generale';
import { Balance } from './etats.service';

const JUIN: Balance = {
  periode: '2026-06',
  periodes: [
    { code: '2026-06', libelle: 'Juin 2026' },
    { code: '2026-05', libelle: 'Mai 2026' },
  ],
  dossier: 'boulangerie-dupont',
  classes: [
    {
      classe: '4',
      libelle: 'Comptes de tiers',
      comptes: [{ numero: '401', libelle: 'Fournisseurs', debit: 0, credit: 186.4, soldeDebiteur: 0, soldeCrediteur: 186.4 }],
      debit: 0,
      credit: 186.4,
      soldeDebiteur: 0,
      soldeCrediteur: 186.4,
    },
    {
      classe: '6',
      libelle: 'Comptes de charges',
      comptes: [{ numero: '607', libelle: null, debit: 186.4, credit: 0, soldeDebiteur: 186.4, soldeCrediteur: 0 }],
      debit: 186.4,
      credit: 0,
      soldeDebiteur: 186.4,
      soldeCrediteur: 0,
    },
  ],
  debit: 186.4,
  credit: 186.4,
  soldeDebiteur: 186.4,
  soldeCrediteur: 186.4,
  equilibree: true,
  ecart: 0,
};
const URL = '/api/dossiers/2/balance';

function texte(element: Element | null | undefined): string {
  return (element?.textContent ?? '').replace(/\s+/g, ' ').trim();
}

describe('US-50 Consulter la balance générale', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BalanceGeneraleComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  async function afficher(balance: Balance = JUIN) {
    const fixture = TestBed.createComponent(BalanceGeneraleComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne(URL).flush(balance);
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  it('RG1, RG2, CA1 : un compte par ligne, sous-total par classe, total général, balance équilibrée', async () => {
    const { page } = await afficher();
    expect(texte(page.querySelector('.entete'))).toContain('Juin 2026');
    expect(texte(page.querySelector('[role=status]'))).toBe(MESSAGE_EQUILIBREE);
    const comptes = page.querySelectorAll('.ligne-compte');
    expect(comptes.length).toBe(2);
    expect([...comptes[0].querySelectorAll('td')].map((td) => texte(td))).toEqual([
      '401',
      'Fournisseurs',
      '',
      '186,40 €',
      '',
      '186,40 €',
    ]);
    expect(texte(page.querySelector('.classe'))).toBe('Classe 4 – Comptes de tiers');
    const cellules = (ligne: Element | null) => [...(ligne?.children ?? [])].map((c) => texte(c));
    expect(cellules(page.querySelector('.sous-total'))).toEqual([
      'Sous-total classe 4',
      '0,00 €',
      '186,40 €',
      '0,00 €',
      '186,40 €',
    ]);
    expect(cellules(page.querySelector('tfoot tr'))).toEqual([
      'Total général',
      '186,40 €',
      '186,40 €',
      '186,40 €',
      '186,40 €',
    ]);
  });

  it('CA3 : balance déséquilibrée, écart affiché', async () => {
    const { page } = await afficher({ ...JUIN, equilibree: false, ecart: 10 });
    expect(texte(page.querySelector('.bandeau--rouge'))).toBe(texte(Object.assign(document.createElement('p'), { textContent: messageEcart(10) })));
    expect(messageEcart(10)).toMatch(/^Balance déséquilibrée : écart de 10,00\s€$/);
  });

  it('changer de période recharge la balance', async () => {
    const { fixture, page } = await afficher();
    const select = page.querySelector<HTMLSelectElement>('#bal-periode')!;
    select.value = '2026-05';
    select.dispatchEvent(new Event('change'));
    http.expectOne(`${URL}?periode=2026-05`).flush({ ...JUIN, periode: '2026-05' });
    await fixture.whenStable();
    expect(texte(page.querySelector('.entete'))).toContain('Mai 2026');
  });

  it('dossier sans écriture : message, ni filtre ni export', async () => {
    const { page } = await afficher({ ...JUIN, periode: null, periodes: [], classes: [] });
    expect(texte(page.querySelector('.vide'))).toContain('Aucun mouvement sur la période');
    expect(page.querySelector('#bal-periode')).toBeNull();
    expect(page.querySelector('.entete button')).toBeNull();
  });

  it('erreur au chargement puis au changement de période : service indisponible', async () => {
    const fixture = TestBed.createComponent(BalanceGeneraleComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne(URL).flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(texte(page.querySelector('[role=alert]'))).toBe('Le service est momentanément indisponible. Réessayez.');

    fixture.componentInstance.charger(null);
    http.expectOne(URL).flush(JUIN);
    await fixture.whenStable();
    fixture.componentInstance.charger('2026-05');
    http.expectOne(`${URL}?periode=2026-05`).flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    expect(texte(page.querySelector('.alerte'))).toBe('Le service est momentanément indisponible. Réessayez.');
  });

  it('RG4 : export CSV nommé balance_<dossier>_<période>.csv', async () => {
    const { page } = await afficher();
    const lien = document.createElement('a');
    const clic = vi.spyOn(lien, 'click').mockImplementation(() => undefined);
    vi.spyOn(document, 'createElement').mockReturnValue(lien);
    vi.spyOn(globalThis.URL, 'createObjectURL').mockReturnValue('blob:csv');
    vi.spyOn(globalThis.URL, 'revokeObjectURL').mockImplementation(() => undefined);
    page.querySelector<HTMLButtonElement>('.entete button')!.click();
    expect(lien.download).toBe('balance_boulangerie-dupont_2026-06.csv');
    expect(clic).toHaveBeenCalled();
  });
});
