import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Transaction, moisCourant } from '../dossiers/transaction.service';
import { SessionService } from '../session/session.service';
import { BanqueClient } from './banque-client';
import { Entreprise, EspaceClientService } from './espace-client.service';

const URL = '/api/espace-client/transactions';
const INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';
const BOULANGERIE: Entreprise = { id: 42, raisonSociale: 'Boulangerie Martin', siren: '812345679' };
const PATISSERIE: Entreprise = { id: 43, raisonSociale: 'Pâtisserie Martin', siren: '812345680' };

function transaction(
  reference: string,
  date: string,
  libelle: string,
  montant: number,
  sens: Transaction['sens'],
) {
  return {
    reference,
    date,
    libelle,
    tiers: libelle.split(' ').pop() ?? '',
    montant,
    sens,
    source: 'BOUCHON',
    validation: null,
  } satisfies Transaction;
}

// CA1 : en juin, un encaissement de 2 400 € et un prélèvement EDF de 186,40 €.
const ENCAISSEMENT = transaction('T1', '2026-06-12', 'Virement client Durand', 2400, 'ENTREE');
const EDF = transaction('T2', '2026-06-05', 'Prélèvement EDF', 186.4, 'SORTIE');
const MAI = transaction('T3', '2026-05-28', 'Virement client Leroy', 90, 'ENTREE');

function texte(element: Element | null | undefined): string {
  return element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
}

describe('US-61 Consulter ses transactions depuis l’espace client', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [BanqueClient],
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

  async function ouvrir(transactions: Transaction[] = [ENCAISSEMENT, EDF, MAI], mois = '2026-06') {
    const fixture = TestBed.createComponent(BanqueClient);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('Chargement…');
    http.expectOne(URL).flush(transactions);
    await fixture.whenStable();
    choisirMois(page, mois);
    await fixture.whenStable();
    return { fixture, page };
  }

  function choisirMois(page: HTMLElement, mois: string) {
    const champ = page.querySelector<HTMLInputElement>('input.mois');
    if (champ) {
      champ.value = mois;
      champ.dispatchEvent(new Event('change'));
    }
  }

  // Texte de chaque élément affiché (cellule, intitulé, montant), séparés par un espace.
  const morceaux = (element: Element | null) =>
    Array.from(element?.querySelectorAll('td, dt, dd') ?? [])
      .map(texte)
      .join(' ');
  const lignes = (page: HTMLElement) => Array.from(page.querySelectorAll('tbody tr'));
  const totaux = (page: HTMLElement) => morceaux(page.querySelector('.totaux'));

  it('CA1, RG1, RG3 : transactions du mois avec date, libellé, tiers, montant et sens ; totaux et solde', async () => {
    const { page } = await ouvrir();

    expect(lignes(page).map(morceaux)).toEqual([
      '12/06/2026 Virement client Durand Durand 2 400,00 € Entrée',
      '05/06/2026 Prélèvement EDF EDF 186,40 € Sortie',
    ]);
    // RG1 : Entrée en vert, Sortie en rouge.
    expect(lignes(page)[0].classList).toContain('entree');
    expect(lignes(page)[1].classList).toContain('sortie');
    expect(totaux(page)).toBe('Entrées 2 400,00 € Sorties 186,40 € Solde 2 213,60 €');
    expect(page.querySelector('.demonstration')).not.toBeNull();
    // RG4 : lecture seule, aucun bouton d'action dans la liste.
    expect(page.querySelector('tbody button')).toBeNull();
  });

  it('CA2, RG2 : filtre « Sorties » puis recherche dans le libellé ; les totaux restent ceux de la période', async () => {
    const { fixture, page } = await ouvrir();

    const sorties = Array.from(page.querySelectorAll<HTMLButtonElement>('.filtre')).find(
      (b) => texte(b) === 'Sorties',
    );
    sorties?.click();
    await fixture.whenStable();
    expect(lignes(page).map((l) => texte(l.querySelector('.libelle')))).toEqual([
      'Prélèvement EDF',
    ]);
    expect(sorties?.getAttribute('aria-pressed')).toBe('true');
    expect(totaux(page)).toContain('Solde 2 213,60 €');

    const recherche = page.querySelector<HTMLInputElement>('input.recherche');
    if (recherche) {
      recherche.value = 'durand';
      recherche.dispatchEvent(new Event('input'));
    }
    await fixture.whenStable();
    expect(texte(page.querySelector('.vide'))).toBe('Aucune transaction sur cette période');
  });

  it('CA3 : période sans transaction -> message et totaux à 0,00 €', async () => {
    const { page } = await ouvrir([ENCAISSEMENT, EDF], '2026-03');

    expect(texte(page.querySelector('.vide'))).toBe('Aucune transaction sur cette période');
    expect(totaux(page)).toBe('Entrées 0,00 € Sorties 0,00 € Solde 0,00 €');
    expect(page.querySelector('table')).toBeNull();
  });

  it('RG2 : mois en cours par défaut ; champ effacé -> retour au mois en cours ; solde négatif en rouge', async () => {
    const { fixture, page } = await ouvrir(
      [transaction('T9', `${moisCourant()}-01`, 'Loyer SCI', 800, 'SORTIE')],
      '',
    );

    expect(page.querySelector<HTMLInputElement>('input.mois')?.value).toBe(moisCourant());
    expect(lignes(page)).toHaveLength(1);
    expect(page.querySelector('.total--solde')?.classList).toContain('negatif');
    expect(page.querySelector('.demonstration')).not.toBeNull();
    fixture.destroy();
  });

  it('RG4 : compte rattaché à aucune entreprise -> message du serveur ; autre erreur -> message générique', async () => {
    const message = "Votre compte n'est rattaché à aucune entreprise";
    const refuse = TestBed.createComponent(BanqueClient);
    await refuse.whenStable();
    http.expectOne(URL).flush({ message }, { status: 403, statusText: 'Forbidden' });
    await refuse.whenStable();
    expect(texte(refuse.nativeElement.querySelector('.alerte'))).toBe(message);
    refuse.destroy();

    const panne = TestBed.createComponent(BanqueClient);
    await panne.whenStable();
    http.expectOne(URL).flush(null, { status: 500, statusText: 'Server Error' });
    await panne.whenStable();
    expect(texte(panne.nativeElement.querySelector('.alerte'))).toBe(INDISPONIBLE);
  });

  it('RG5 (US-17) : l’entreprise choisie dans le menu ; changer d’entreprise recharge la page', async () => {
    const service = TestBed.inject(EspaceClientService);
    service.entreprises.set([BOULANGERIE, PATISSERIE]);
    service.entreprise.set(43);
    const fixture = TestBed.createComponent(BanqueClient);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(texte(page.querySelector('.sous-titre'))).toContain('Données de Pâtisserie Martin');
    const premiere = http.expectOne(`${URL}?entreprise=43`);

    // Réponse de l'ancienne entreprise arrivée après le changement : ignorée.
    service.entreprise.set(42);
    await fixture.whenStable();
    premiere.flush([EDF]);
    http.expectOne(`${URL}?entreprise=42`).flush([]);
    await fixture.whenStable();
    expect(texte(page.querySelector('.sous-titre'))).toContain('Données de Boulangerie Martin');
    expect(page.querySelector('.demonstration')).toBeNull();
  });
});
