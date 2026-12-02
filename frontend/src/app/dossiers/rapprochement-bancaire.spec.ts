import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MESSAGE_SOLDE, RapprochementBancaireComponent } from './rapprochement-bancaire';
import { RapprochementBancaire, ecart, lireMontant, resumePointage } from './rapprochement-bancaire.service';

// CA2 : un chèque de 300 € émis le 12/06 n'est pas encore passé sur le relevé.
const JUIN: RapprochementBancaire = {
  mois: '2026-06',
  moisDisponibles: [
    { code: '2026-06', libelle: 'Juin 2026' },
    { code: '2026-05', libelle: 'Mai 2026' },
  ],
  finDeMois: '2026-06-30',
  solde512: 14513.6,
  soldeReleve: null,
  lignes: [
    { id: 7, date: '2026-06-05', libelle: 'Prélèvement EDF', debit: 0, credit: 186.4, pointee: true },
    { id: 8, date: '2026-06-12', libelle: 'Chèque 0012 Metro', debit: 0, credit: 300, pointee: false },
  ],
  pointees: 1,
  nonPointees: 1,
  rapprocheLe: null,
  rapprochePar: null,
  exporte: false,
};
const URL = '/api/dossiers/2/rapprochement-bancaire';

function texte(element: Element | null | undefined): string {
  return (element?.textContent ?? '').replace(/\s+/g, ' ').trim();
}

describe('US-48 Établir l\'état de rapprochement bancaire', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RapprochementBancaireComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function afficher(etat: RapprochementBancaire = JUIN) {
    const fixture = TestBed.createComponent(RapprochementBancaireComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne(URL).flush(etat);
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  async function saisir(fixture: { whenStable: () => Promise<unknown> }, page: HTMLElement, valeur: string) {
    const champ = page.querySelector<HTMLInputElement>('#rb-solde')!;
    champ.value = valeur;
    champ.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  function bouton(page: HTMLElement): HTMLButtonElement {
    return page.querySelector<HTMLButtonElement>('.bouton')!;
  }

  it('montants saisis, écart et résumé', () => {
    expect(lireMontant('15 231,01 €')).toBe(15231.01);
    expect(lireMontant('-120')).toBe(-120);
    expect(lireMontant('12,345')).toBeNull();
    expect(lireMontant('abc')).toBeNull();
    expect(ecart(14813.6, 14513.6)).toBe(300);
    expect(resumePointage(5, 1)).toBe('5 lignes pointées · 1 non pointée');
    expect(resumePointage(1, 2)).toBe('1 ligne pointée · 2 non pointées');
  });

  it('RG1, RG2, RG3 : mois, solde du 512, lignes pointées ou non', async () => {
    const { page } = await afficher();
    expect(texte(page.querySelector('.entete'))).toContain('Juin 2026');
    expect(texte(page.querySelector('.controle__entete'))).toContain('1 ligne pointée · 1 non pointée');
    expect(texte(page.querySelector('label[for=rb-solde]'))).toBe('Solde du relevé au 30/06/2026');
    expect(texte(page.querySelector('.soldes__ligne'))).toContain('14 513,60');
    expect(page.querySelector('.ecart')).toBeNull();
    const lignes = page.querySelectorAll('tbody tr');
    expect([...lignes[1].querySelectorAll('td')].slice(1).map((td) => texte(td))).toEqual([
      '12/06/2026',
      'Chèque 0012 Metro',
      '',
      '300,00',
      'Non pointée',
    ]);
    expect(lignes[1].classList).toContain('non-pointee');
    expect(lignes[0].querySelector('input')?.getAttribute('aria-label')).toBe('Pointer Prélèvement EDF');
    expect(texte(page.querySelector('.controle__pied'))).toBe(
      'La ligne non pointée explique l\'écart : Chèque 0012 Metro du 12/06 n\'apparaît pas encore sur le relevé.',
    );
  });

  it('CA2, CA3 : écart de 300,00 €, le clic affiche « Impossible : écart restant de 300,00 € »', async () => {
    const { fixture, page } = await afficher();
    await saisir(fixture, page, '14 813,60');
    expect(texte(page.querySelector('.ecart'))).toContain('300,00');
    expect(page.querySelector('.ecart')?.classList).not.toContain('ecart--nul');
    expect(bouton(page).getAttribute('aria-disabled')).toBe('true');

    bouton(page).click();
    await fixture.whenStable();
    const requete = http.expectOne(`${URL}/2026-06`);
    expect(requete.request.method).toBe('POST');
    expect(requete.request.body).toEqual({ soldeReleve: '14 813,60' });
    requete.flush({ message: 'Impossible : écart restant de 300,00 €' }, { status: 409, statusText: 'Conflit' });
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=alert]'))).toBe('Impossible : écart restant de 300,00 €');
  });

  it('CA1, RG4 : écart nul, bouton actif, mois rapproché puis rouvert', async () => {
    const { fixture, page } = await afficher();
    await saisir(fixture, page, '14513,60');
    expect(texte(page.querySelector('.ecart'))).toContain('0,00');
    expect(page.querySelector('.ecart')?.classList).toContain('ecart--nul');
    expect(bouton(page).getAttribute('aria-disabled')).toBe('false');

    bouton(page).click();
    await fixture.whenStable();
    http.expectOne(`${URL}/2026-06`).flush({
      ...JUIN,
      soldeReleve: 14513.6,
      rapprocheLe: '2026-06-30T10:00:00Z',
      rapprochePar: 'Lucie Moreau',
    });
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=status]'))).toBe(
      'Juin 2026 est rapproché le 30/06/2026 par Lucie Moreau. Les lignes pointées ne sont plus modifiables.',
    );
    expect(page.querySelector<HTMLInputElement>('tbody input')?.disabled).toBe(true);
    expect(page.querySelector<HTMLInputElement>('#rb-solde')?.disabled).toBe(true);

    bouton(page).click();
    await fixture.whenStable();
    const rouvrir = http.expectOne(`${URL}/2026-06`);
    expect(rouvrir.request.method).toBe('DELETE');
    rouvrir.flush({ ...JUIN, soldeReleve: 14513.6 });
    await fixture.whenStable();
    expect(page.querySelector('[role=status]')).toBeNull();
    expect(page.querySelector<HTMLInputElement>('#rb-solde')?.value).toContain('14');
  });

  it('RG1 : solde mal saisi, rien n\'est envoyé', async () => {
    const { fixture, page } = await afficher();
    await saisir(fixture, page, 'abc');
    bouton(page).click();
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=alert]'))).toBe(MESSAGE_SOLDE);
  });

  it('RG3 : pointer une ligne ; refus affiché', async () => {
    const { fixture, page } = await afficher();
    const cases = page.querySelectorAll<HTMLInputElement>('tbody input');
    cases[1].click();
    await fixture.whenStable();
    const requete = http.expectOne(`${URL}/2026-06/lignes/8`);
    expect(requete.request.method).toBe('PUT');
    expect(requete.request.body).toEqual({ pointee: true });
    requete.flush({
      ...JUIN,
      lignes: JUIN.lignes.map((l) => ({ ...l, pointee: true })),
      pointees: 2,
      nonPointees: 0,
    });
    await fixture.whenStable();
    expect(texte(page.querySelector('.controle__entete'))).toContain('2 lignes pointées · 0 non pointée');
    expect(page.querySelector('.controle__pied')).toBeNull();

    page.querySelectorAll<HTMLInputElement>('tbody input')[0].click();
    await fixture.whenStable();
    http
      .expectOne(`${URL}/2026-06/lignes/7`)
      .flush({ message: 'Les écritures de ce mois sont exportées' }, { status: 409, statusText: 'Conflit' });
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=alert]'))).toBe('Les écritures de ce mois sont exportées');
  });

  it('changer de mois, mois exporté, plusieurs lignes non pointées', async () => {
    const { fixture, page } = await afficher({
      ...JUIN,
      exporte: true,
      lignes: JUIN.lignes.map((l) => ({ ...l, pointee: false })),
      pointees: 0,
      nonPointees: 2,
    });
    expect(page.querySelector('.bouton')?.getAttribute('aria-disabled')).toBe('true');
    expect(texte(page.querySelector('[role=status]'))).toContain('exportées');
    expect(texte(page.querySelector('.controle__pied'))).toContain('Les 2 lignes non pointées');

    const select = page.querySelector<HTMLSelectElement>('#rb-mois')!;
    select.value = '2026-05';
    select.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    http.expectOne(`${URL}?mois=2026-05`).flush({ ...JUIN, mois: '2026-05', lignes: [], pointees: 0, nonPointees: 0 });
    await fixture.whenStable();
    expect(texte(page.querySelector('.vide'))).toContain('Aucune ligne ne passe par le compte 512 en Mai 2026');
  });

  it('état vide et service indisponible', async () => {
    const { page } = await afficher({ ...JUIN, mois: null, moisDisponibles: [], finDeMois: null, lignes: [] });
    expect(texte(page.querySelector('.vide'))).toContain('Aucune opération sur ce mois');

    const fixture = TestBed.createComponent(RapprochementBancaireComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    http.expectOne(URL).flush(null, { status: 503, statusText: 'Indisponible' });
    await fixture.whenStable();
    expect(texte(fixture.nativeElement.querySelector('[role=alert]'))).toBe(
      'Le service est momentanément indisponible. Réessayez.',
    );
  });
});
