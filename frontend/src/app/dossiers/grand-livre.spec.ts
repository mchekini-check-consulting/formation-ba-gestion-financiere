import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { GrandLivre } from './etats.service';
import { GrandLivreComponent, MESSAGE_SANS_MOUVEMENT } from './grand-livre';

const JUIN: GrandLivre = {
  periode: '2026-06',
  periodes: [
    { code: '2026-06', libelle: 'Juin 2026' },
    { code: '2026-05', libelle: 'Mai 2026' },
  ],
  dossier: 'boulangerie-dupont',
  du: null,
  au: null,
  comptes: [
    {
      numero: '401',
      libelle: 'Fournisseurs',
      soldeOuverture: -50,
      mouvements: [{ date: '2026-06-12', piece: 'F-1', libelle: 'EDF F-1', debit: 0, credit: 186.4, solde: -236.4 }],
      totalDebit: 0,
      totalCredit: 186.4,
      soldeCloture: -236.4,
    },
    {
      numero: '607',
      libelle: null,
      soldeOuverture: 100,
      mouvements: [],
      totalDebit: 0,
      totalCredit: 0,
      soldeCloture: 100,
    },
  ],
  totalDebit: 0,
  totalCredit: 186.4,
};
const URL = '/api/dossiers/2/grand-livre';

function texte(element: Element | null | undefined): string {
  return (element?.textContent ?? '').replace(/\s+/g, ' ').trim();
}

describe('US-49 Consulter le grand livre', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [GrandLivreComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  async function afficher(grandLivre: GrandLivre = JUIN) {
    const fixture = TestBed.createComponent(GrandLivreComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne(URL).flush(grandLivre);
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  it('RG1, RG2 : un bloc par compte, solde d\'ouverture, solde progressif, totaux et clôture', async () => {
    const { page } = await afficher();
    expect(texte(page.querySelector('.entete'))).toContain('Juin 2026 · 2 comptes');
    const blocs = page.querySelectorAll('.compte-gl');
    expect(blocs.length).toBe(2);
    expect(texte(blocs[0].querySelector('h3'))).toBe('401 Fournisseurs');
    expect(texte(blocs[0].querySelector('.ouverture'))).toContain('50,00 € C');
    const ligne = texte(blocs[0].querySelectorAll('tbody tr')[1]);
    expect(ligne).toContain('12/06/2026');
    expect(ligne).toContain('F-1');
    expect(ligne).toContain('236,40 € C');
    expect(texte(blocs[0].querySelector('.cloture'))).toBe('236,40 € C');
    // CA3 : compte sans mouvement, avec son solde d'ouverture.
    expect(texte(blocs[1].querySelector('h3'))).toBe('607');
    expect(texte(blocs[1].querySelector('.sans-mouvement'))).toBe(MESSAGE_SANS_MOUVEMENT);
    expect(texte(blocs[1].querySelector('.ouverture'))).toContain('100,00 € D');
    expect(texte(page.querySelector('.total-general'))).toContain('0,00 €');
  });

  it('RG3 : changer de période, filtrer une plage de comptes, revenir à tous les comptes', async () => {
    const { fixture, page } = await afficher();
    const select = page.querySelector<HTMLSelectElement>('#gl-periode')!;
    select.value = '2026-05';
    select.dispatchEvent(new Event('change'));
    http.expectOne(`${URL}?periode=2026-05`).flush({ ...JUIN, periode: '2026-05' });
    await fixture.whenStable();
    expect(texte(page.querySelector('.entete'))).toContain('Mai 2026');

    const du = page.querySelector<HTMLInputElement>('#gl-du')!;
    const au = page.querySelector<HTMLInputElement>('#gl-au')!;
    du.value = ' 6 ';
    du.dispatchEvent(new Event('input'));
    au.value = '6999';
    au.dispatchEvent(new Event('input'));
    page.querySelector<HTMLFormElement>('form.filtres')!.dispatchEvent(new Event('submit'));
    http
      .expectOne(`${URL}?periode=2026-05&du=6&au=6999`)
      .flush({ ...JUIN, periode: '2026-05', du: '6', au: '6999', comptes: [] });
    await fixture.whenStable();
    expect(texte(page.querySelector('.entete'))).toContain('comptes 6 à 6999');
    expect(texte(page.querySelector('p.vide'))).toBe(MESSAGE_SANS_MOUVEMENT);

    page.querySelector<HTMLButtonElement>('button.lien')!.click();
    http.expectOne(`${URL}?periode=2026-05`).flush(JUIN);
    await fixture.whenStable();
    expect(page.querySelector('button.lien')).toBeNull();
  });

  it('dossier sans écriture : message, ni filtre ni export', async () => {
    const { page } = await afficher({ ...JUIN, periode: null, periodes: [], comptes: [] });
    expect(texte(page.querySelector('.vide'))).toContain(MESSAGE_SANS_MOUVEMENT);
    expect(page.querySelector('.filtres')).toBeNull();
    expect(page.querySelector('.entete button')).toBeNull();
  });

  it('plage de comptes refusée (400) : message du backend ; autre erreur : service indisponible', async () => {
    const { fixture, page } = await afficher();
    page.querySelector<HTMLFormElement>('form.filtres')!.dispatchEvent(new Event('submit'));
    http
      .expectOne(`${URL}?periode=2026-06`)
      .flush({ message: 'Plage de comptes invalide' }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=alert]'))).toBe('Plage de comptes invalide');

    page.querySelector<HTMLFormElement>('form.filtres')!.dispatchEvent(new Event('submit'));
    http.expectOne(`${URL}?periode=2026-06`).flush(null, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=alert]'))).toBe('Le service est momentanément indisponible. Réessayez.');
  });

  it('chargement impossible : service indisponible', async () => {
    const fixture = TestBed.createComponent(GrandLivreComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne(URL).flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    expect(texte(fixture.nativeElement.querySelector('[role=alert]'))).toBe(
      'Le service est momentanément indisponible. Réessayez.',
    );
  });

  it('RG4 : export CSV nommé grand-livre_<dossier>_<période>.csv', async () => {
    const { page } = await afficher();
    const lien = document.createElement('a');
    const clic = vi.spyOn(lien, 'click').mockImplementation(() => undefined);
    vi.spyOn(document, 'createElement').mockReturnValue(lien);
    vi.spyOn(globalThis.URL, 'createObjectURL').mockReturnValue('blob:csv');
    vi.spyOn(globalThis.URL, 'revokeObjectURL').mockImplementation(() => undefined);
    page.querySelector<HTMLButtonElement>('.entete button')!.click();
    expect(lien.download).toBe('grand-livre_boulangerie-dupont_2026-06.csv');
    expect(clic).toHaveBeenCalled();
  });
});
