import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { InactiviteService } from '../session/inactivite.service';
import { SessionService } from '../session/session.service';
import { CLE_MENU_REPLIE, Espace } from './espace';
import { EspaceClient } from './espace-client';
import { EspaceClientService, initiales, sirenLisible } from './espace-client.service';

describe('Espace connecté (US-07)', () => {
  let http: HttpTestingController;
  let navigate: ReturnType<typeof vi.spyOn>;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [Espace, EspaceClient],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  });

  // US-62 : les graphiques de l'accueil chargent les transactions ; testés dans graphiques-client.spec.ts.
  afterEach(() => {
    http.match((r) => r.url === '/api/espace-client/transactions');
    http.verify();
  });

  function connecter(role: 'COLLABORATEUR' | 'DIRIGEANT', nomAffiche: string) {
    TestBed.inject(SessionService).ouvrir({ jeton: 'jeton', role, nomAffiche });
  }

  /** US-18 : le menu d'un collaborateur charge les modules à venir. */
  function modules(liste: unknown[] = []) {
    http.expectOne('/api/modules').flush(liste);
  }

  it('collaborateur : menu « Dossiers », nom et initiales', async () => {
    connecter('COLLABORATEUR', 'Jean Dupont');
    const fixture = TestBed.createComponent(Espace);
    await fixture.whenStable();
    modules([{ code: 'CRM', nom: 'CRM', description: null, statut: 'BIENTOT_DISPONIBLE' }]);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.menu__liens')?.textContent).toContain('Dossiers');
    // US-18 : rubrique Modules sous Dossiers.
    expect(page.querySelector('.menu__liens app-modules-menu')?.textContent).toContain('CRM');
    expect(page.querySelector('[data-testid=nom-utilisateur]')?.textContent).toBe('Jean Dupont');
    expect(page.querySelector('.avatar')?.textContent).toBe('JD');
    expect(page.textContent).toContain('Collaborateur');
    fixture.destroy();
  });

  it('mobile : bouton « Menu » qui déplie et replie le menu, lien « Aller au contenu »', async () => {
    connecter('COLLABORATEUR', 'Jean Dupont');
    const fixture = TestBed.createComponent(Espace);
    await fixture.whenStable();
    modules();
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const bouton = page.querySelector<HTMLButtonElement>('.barre-mobile__bouton')!;
    const menu = page.querySelector('#menu-principal')!;
    expect(bouton.getAttribute('aria-controls')).toBe('menu-principal');
    expect(bouton.getAttribute('aria-expanded')).toBe('false');
    expect(menu.classList).not.toContain('menu--ouvert');

    bouton.click();
    await fixture.whenStable();
    expect(bouton.getAttribute('aria-expanded')).toBe('true');
    expect(menu.classList).toContain('menu--ouvert');

    // Un choix dans le menu le referme.
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    page.querySelector<HTMLAnchorElement>('.menu__liens a')!.click();
    await fixture.whenStable();
    expect(menu.classList).not.toContain('menu--ouvert');

    // Échap le referme aussi.
    bouton.click();
    await fixture.whenStable();
    menu.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await fixture.whenStable();
    expect(bouton.getAttribute('aria-expanded')).toBe('false');

    expect(page.querySelector('.lien-evitement')?.getAttribute('href')).toBe('#contenu');
    expect(page.querySelector('main#contenu')).not.toBeNull();
    fixture.destroy();
  });

  it('grand écran : menu réduit en icônes, choix mémorisé, info-bulles sur les liens', async () => {
    localStorage.removeItem(CLE_MENU_REPLIE);
    connecter('COLLABORATEUR', 'Jean Dupont');
    const fixture = TestBed.createComponent(Espace);
    await fixture.whenStable();
    modules();
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const bouton = page.querySelector<HTMLButtonElement>('.menu__replier')!;
    const menu = page.querySelector('#menu-principal')!;
    expect(bouton.getAttribute('aria-label')).toBe('Réduire le menu');
    expect(menu.classList).not.toContain('menu--replie');
    expect(page.querySelector('.menu__liens a')?.getAttribute('title')).toBeNull();

    bouton.click();
    await fixture.whenStable();
    expect(menu.classList).toContain('menu--replie');
    expect(bouton.getAttribute('aria-label')).toBe('Agrandir le menu');
    expect(bouton.getAttribute('aria-expanded')).toBe('false');
    expect(localStorage.getItem(CLE_MENU_REPLIE)).toBe('true');
    expect(page.querySelector('.menu__liens a')?.getAttribute('title')).toBe('Dossiers');
    expect(page.querySelector('.menu__deconnexion')?.getAttribute('title')).toBe('Se déconnecter');
    // Libellés toujours présents pour les lecteurs d'écran.
    expect(page.querySelector('.menu__liens')?.textContent).toContain('Dossiers');
    fixture.destroy();

    // Le choix est repris à la visite suivante.
    const suivante = TestBed.createComponent(Espace);
    await suivante.whenStable();
    modules();
    await suivante.whenStable();
    const page2 = suivante.nativeElement as HTMLElement;
    expect(page2.querySelector('#menu-principal')?.classList).toContain('menu--replie');
    page2.querySelector<HTMLButtonElement>('.menu__replier')!.click();
    await suivante.whenStable();
    expect(localStorage.getItem(CLE_MENU_REPLIE)).toBe('false');
    suivante.destroy();
  });

  it('menu réduit : le sélecteur d’entreprise rouvre le menu et affiche la liste', async () => {
    localStorage.setItem(CLE_MENU_REPLIE, 'true');
    const { fixture, page } = await menuDirigeant([BOULANGERIE, PATISSERIE]);
    const choisie = page.querySelector<HTMLButtonElement>('.entreprises__choisie')!;
    expect(choisie.getAttribute('title')).toBe('Boulangerie Dupont');
    choisie.click();
    await fixture.whenStable();
    expect(page.querySelector('#menu-principal')?.classList).not.toContain('menu--replie');
    expect(page.querySelector('[role=listbox]')).not.toBeNull();
    localStorage.removeItem(CLE_MENU_REPLIE);
  });

  it('US-19 : menu « Équipe » pour les administrateurs du cabinet seulement', async () => {
    connecter('COLLABORATEUR', 'Jean Dupont');
    const fixture = TestBed.createComponent(Espace);
    await fixture.whenStable();
    modules();
    const menu = () => (fixture.nativeElement as HTMLElement).querySelector('.menu__liens')?.textContent;
    expect(menu()).not.toContain('Équipe');
    TestBed.inject(SessionService).ouvrir({
      jeton: 'j',
      role: 'COLLABORATEUR',
      nomAffiche: 'Claire Martin',
      administrateur: true,
    });
    await fixture.whenStable();
    expect(menu()).toContain('Équipe');
    fixture.destroy();
  });

  it('dirigeant : menu « Mon espace »', async () => {
    connecter('DIRIGEANT', 'Sophie Martin');
    const fixture = TestBed.createComponent(Espace);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('.menu__liens')?.textContent).toContain('Mon espace');
    expect(page.querySelector('app-modules-menu')).toBeNull();
    // US-61 : page « Banque » de l'espace client.
    expect(page.querySelector('.lien-banque')?.getAttribute('href')).toBe('/espace-client/banque');
    // US-17 : le menu d'un dirigeant charge ses entreprises.
    http.expectOne('/api/espace-client/entreprises').flush([]);
    fixture.destroy();
  });

  it('CA1 : « Se déconnecter » ferme la session et ramène à la connexion', async () => {
    connecter('COLLABORATEUR', 'Jean Dupont');
    const fixture = TestBed.createComponent(Espace);
    await fixture.whenStable();
    modules();
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('.menu__deconnexion')!.click();
    const requete = http.expectOne('/api/auth/deconnexion');
    expect(requete.request.headers.get('Authorization')).toBe('Bearer jeton');
    requete.flush(null);
    expect(TestBed.inject(SessionService).jeton()).toBeNull();
    expect(navigate).toHaveBeenCalledWith(['/connexion'], { queryParams: { raison: 'deconnexion' } });
  });

  it('RG2 : avertissement « Votre session va expirer dans 2:00 » et ses deux boutons', async () => {
    connecter('COLLABORATEUR', 'Jean Dupont');
    const fixture = TestBed.createComponent(Espace);
    await fixture.whenStable();
    modules();
    const inactivite = TestBed.inject(InactiviteService);
    inactivite.secondesRestantes.set(120);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('[role=dialog] h2')?.textContent).toContain('Votre session va expirer dans 2:00');

    const resterConnecte = vi.spyOn(inactivite, 'resterConnecte').mockImplementation(() => undefined);
    page.querySelector<HTMLButtonElement>('.dialogue .bouton:not(.bouton--clair)')!.click();
    expect(resterConnecte).toHaveBeenCalled();

    page.querySelector<HTMLButtonElement>('.dialogue .bouton--clair')!.click();
    http.expectOne('/api/auth/deconnexion').flush(null);
    expect(navigate).toHaveBeenCalledWith(['/connexion'], { queryParams: { raison: 'deconnexion' } });
  });

  it('page espace client du dirigeant', async () => {
    connecter('DIRIGEANT', 'Sophie Martin');
    const client = TestBed.createComponent(EspaceClient);
    await client.whenStable();
    expect((client.nativeElement as HTMLElement).querySelector('h1')?.textContent).toBe('Bonjour Sophie Martin');
    http.expectOne('/api/espace-client/factures?sens=ACHAT').flush([]);
  });

  const BOULANGERIE = { id: 42, raisonSociale: 'Boulangerie Dupont', siren: '812345678' };
  const PATISSERIE = { id: 43, raisonSociale: 'Pâtisserie Dupont SAS', siren: '812987654' };

  async function menuDirigeant(entreprises: object[] | null) {
    connecter('DIRIGEANT', 'Sophie Dupont');
    const fixture = TestBed.createComponent(Espace);
    await fixture.whenStable();
    const requete = http.expectOne('/api/espace-client/entreprises');
    if (entreprises === null) {
      requete.flush(null, { status: 503, statusText: 'Unavailable' });
    } else {
      requete.flush(entreprises);
    }
    await fixture.whenStable();
    return { fixture, page: fixture.nativeElement as HTMLElement };
  }

  it('US-17 RG2 : une seule entreprise (ou liste indisponible) -> pas de sélecteur', async () => {
    const une = await menuDirigeant([BOULANGERIE]);
    expect(une.page.querySelector('.entreprises')).toBeNull();
    expect(une.page.querySelector('.menu__liens')?.textContent).toContain('Mon espace');
    une.fixture.destroy();
  });

  it('US-17 : liste des entreprises indisponible -> pas de sélecteur', async () => {
    const { fixture, page } = await menuDirigeant(null);
    expect(page.querySelector('.entreprises')).toBeNull();
    fixture.destroy();
  });

  it('US-17 RG2, RG3 : sélecteur du menu (maquette « Espace client ») : initiales, SIREN, coche, choix', async () => {
    const { fixture, page } = await menuDirigeant([BOULANGERIE, PATISSERIE]);
    const choisie = page.querySelector<HTMLButtonElement>('.entreprises__choisie')!;
    expect(page.querySelector('.entreprises__titre')?.textContent).toBe('Entreprise');
    expect(choisie.querySelector('.pastille')?.textContent).toBe('BD');
    expect(choisie.querySelector('.entreprises__nom')?.textContent).toBe('Boulangerie Dupont');
    expect(choisie.getAttribute('aria-expanded')).toBe('false');
    expect(page.querySelector('[role=listbox]')).toBeNull();

    choisie.click();
    await fixture.whenStable();
    const options = Array.from(page.querySelectorAll<HTMLLIElement>('[role=option]'));
    const texte = (o: Element, classe: string) => o.querySelector(classe)?.textContent?.trim() ?? null;
    expect(
      options.map((o) => [
        texte(o, '.pastille'),
        texte(o, '.entreprises__option'),
        texte(o, '.entreprises__siren'),
        texte(o, '.entreprises__coche'),
      ]),
    ).toEqual([
      ['BD', 'Boulangerie Dupont', 'SIREN 812 345 678', '✓'],
      ['PD', 'Pâtisserie Dupont SAS', 'SIREN 812 987 654', null],
    ]);
    expect(options.map((o) => o.getAttribute('aria-selected'))).toEqual(['true', 'false']);
    expect(options[0].querySelector('.pastille')?.classList).toContain('pastille--orange');
    expect(options[1].querySelector('.pastille')?.classList).toContain('pastille--bleue');

    options[1].click();
    await fixture.whenStable();
    expect(TestBed.inject(EspaceClientService).entreprise()).toBe(43);
    expect(page.querySelector('[role=listbox]')).toBeNull();
    expect(page.querySelector('.entreprises__choisie')?.textContent).toContain('Pâtisserie Dupont SAS');

    // Au clavier : Entrée choisit, Échap referme.
    page.querySelector<HTMLButtonElement>('.entreprises__choisie')!.click();
    await fixture.whenStable();
    page.querySelectorAll('[role=option]')[0].dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    await fixture.whenStable();
    expect(TestBed.inject(EspaceClientService).entreprise()).toBe(42);
    page.querySelector<HTMLButtonElement>('.entreprises__choisie')!.click();
    await fixture.whenStable();
    page.querySelectorAll('[role=option]')[1].dispatchEvent(new KeyboardEvent('keydown', { key: ' ' }));
    await fixture.whenStable();
    expect(TestBed.inject(EspaceClientService).entreprise()).toBe(43);
    page.querySelector<HTMLButtonElement>('.entreprises__choisie')!.click();
    await fixture.whenStable();
    page.querySelector('.entreprises')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await fixture.whenStable();
    expect(page.querySelector('[role=listbox]')).toBeNull();
    fixture.destroy();
  });

  it('US-17 : entreprise choisie par un autre compte oubliée au chargement', async () => {
    TestBed.inject(EspaceClientService).entreprise.set(99);
    const { fixture } = await menuDirigeant([BOULANGERIE, PATISSERIE]);
    expect(TestBed.inject(EspaceClientService).entreprise()).toBeNull();
    fixture.destroy();
  });

  it('US-17 : initiales et SIREN lisibles', () => {
    expect(initiales('Boulangerie Dupont')).toBe('BD');
    expect(initiales('Pâtisserie Dupont SAS')).toBe('PD');
    expect(initiales('  SARL & Co ')).toBe('SC');
    expect(sirenLisible('812345678')).toBe('812 345 678');
  });
});
