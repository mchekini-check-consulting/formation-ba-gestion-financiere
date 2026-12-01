import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ExportFec } from './ecriture.service';
import {
  ExportFecComponent,
  MESSAGE_PERIODE,
  MESSAGE_RIEN,
  messageDesequilibrees,
  messageExporte,
  messageNonValidees,
} from './export-fec';

const ADRESSE = '/api/dossiers/2/ecritures/export-fec';
const JUIN: ExportFec = {
  du: '2026-06-01',
  au: '2026-06-30',
  nomFichier: '812345679FEC20260630.txt',
  contenu: 'JournalCode\tJournalLib\r\n',
  ecritures: 42,
  ecrituresDesequilibrees: 0,
  operationsNonValidees: 0,
};

function texte(element: Element | null | undefined): string {
  return (element?.textContent ?? '').replace(/\s+/g, ' ').trim();
}

describe('US-40 Exporter les écritures au format FEC', () => {
  let http: HttpTestingController;
  let lien: { click: ReturnType<typeof vi.fn>; href: string; download: string };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ExportFecComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    lien = { click: vi.fn(), href: '', download: '' };
    const creer = document.createElement.bind(document);
    vi.spyOn(document, 'createElement').mockImplementation((nom: string) =>
      nom === 'a' ? (lien as unknown as HTMLElement) : creer(nom),
    );
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:fec');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  async function afficher() {
    const fixture = TestBed.createComponent(ExportFecComponent);
    fixture.componentRef.setInput('dossierId', 2);
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  function saisir(page: HTMLElement, id: string, valeur: string) {
    const champ = page.querySelector<HTMLInputElement>(id)!;
    champ.value = valeur;
    champ.dispatchEvent(new Event('input'));
  }

  async function exporter(fixture: { whenStable(): Promise<unknown> }, page: HTMLElement) {
    page.querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    await fixture.whenStable();
  }

  it('par défaut, le mois en cours ; rien n’est appelé avant le clic', async () => {
    const { page } = await afficher();
    const du = page.querySelector<HTMLInputElement>('#fec-du')!.value;
    const au = page.querySelector<HTMLInputElement>('#fec-au')!.value;
    expect(du).toMatch(/^\d{4}-\d{2}-01$/);
    expect(au.slice(0, 7)).toBe(du.slice(0, 7));
    expect(Number(au.slice(8))).toBeGreaterThanOrEqual(28);
  });

  it('RG1, CA1 : la période est envoyée, le fichier est téléchargé, le nombre d’écritures affiché', async () => {
    const { fixture, page } = await afficher();
    saisir(page, '#fec-du', '2026-06-01');
    saisir(page, '#fec-au', '2026-06-30');
    await exporter(fixture, page);

    const requete = http.expectOne(ADRESSE);
    expect(requete.request.method).toBe('POST');
    expect(requete.request.body).toEqual({ du: '2026-06-01', au: '2026-06-30' });
    expect(texte(page.querySelector('button[type=submit]'))).toBe('Export en cours…');
    requete.flush(JUIN);
    await fixture.whenStable();

    expect(lien.download).toBe('812345679FEC20260630.txt');
    expect(lien.click).toHaveBeenCalled();
    expect(texte(page.querySelector('[role=status]'))).toBe(messageExporte(42, '812345679FEC20260630.txt'));
    expect(messageExporte(42, 'f.txt')).toBe('42 écritures exportées dans f.txt');
    expect(messageExporte(1, 'f.txt')).toBe('1 écriture exportée dans f.txt');
    expect(page.querySelector('.non-validees')).toBeNull();
    expect(page.querySelector('.desequilibrees')).toBeNull();
  });

  it('CA2, RG3 : rien de nouveau, pas de téléchargement ; opérations non validées et écritures déséquilibrées signalées', async () => {
    const { fixture, page } = await afficher();
    await exporter(fixture, page);
    http.expectOne(ADRESSE).flush({
      ...JUIN,
      nomFichier: null,
      contenu: null,
      ecritures: 0,
      operationsNonValidees: 3,
      ecrituresDesequilibrees: 1,
    });
    await fixture.whenStable();

    expect(lien.click).not.toHaveBeenCalled();
    expect(texte(page.querySelector('[role=status]'))).toBe(MESSAGE_RIEN);
    expect(texte(page.querySelector('.non-validees'))).toBe(messageNonValidees(3));
    expect(texte(page.querySelector('.desequilibrees'))).toBe(messageDesequilibrees(1));
    expect(messageNonValidees(1)).toContain('1 opération bancaire non validée');
    expect(messageDesequilibrees(2)).toContain('2 écritures déséquilibrées');
  });

  it('période incomplète ou à l’envers : refusée sans appel', async () => {
    const { fixture, page } = await afficher();
    saisir(page, '#fec-du', '2026-06-30');
    saisir(page, '#fec-au', '2026-06-01');
    await exporter(fixture, page);
    expect(texte(page.querySelector('[role=alert]'))).toBe(MESSAGE_PERIODE);

    saisir(page, '#fec-du', '');
    await exporter(fixture, page);
    expect(texte(page.querySelector('[role=alert]'))).toBe(MESSAGE_PERIODE);
  });

  it('erreurs du serveur : message du serveur, dossier introuvable, service indisponible', async () => {
    const { fixture, page } = await afficher();
    await exporter(fixture, page);
    http.expectOne(ADRESSE).flush({ message: 'Période refusée' }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=alert]'))).toBe('Période refusée');

    await exporter(fixture, page);
    http.expectOne(ADRESSE).flush(null, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=alert]'))).toBe('Dossier introuvable ou accès non autorisé');

    await exporter(fixture, page);
    http.expectOne(ADRESSE).flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    expect(texte(page.querySelector('[role=alert]'))).toBe('Le service est momentanément indisponible. Réessayez.');
    expect(texte(page.querySelector('button[type=submit]'))).toBe('Exporter le FEC');
  });
});
