import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Lettrage, ReconciliationFacture } from './rapprochement.service';
import {
  BlocReconciliation,
  MESSAGE_ANNULATION_IMPOSSIBLE,
  MESSAGE_AUCUNE_OPERATION,
  MESSAGE_RECONCILIATION_INDISPONIBLE,
  QUESTION_ANNULATION,
} from './reconciliation-facture';

function texte(element: Element | null | undefined): string {
  return element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
}

const OPERATION = { reference: 'bouchon-36', date: '2026-11-26', libelle: 'VIR Traiteur Rousseau - Facture F-107', montant: 1480 };

describe('US-25 Bloc « Réconciliation » de la fiche facture', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BlocReconciliation],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function afficher(reponse: ReconciliationFacture | 'erreur') {
    const fixture = TestBed.createComponent(BlocReconciliation);
    fixture.componentRef.setInput('dossierId', '42');
    fixture.componentRef.setInput('factureId', 5);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    expect(texte(page)).toContain('Chargement…');
    const requete = http.expectOne('/api/dossiers/42/factures/5/rapprochement');
    if (reponse === 'erreur') {
      requete.flush(null, { status: 503, statusText: 'Unavailable' });
    } else {
      requete.flush(reponse);
    }
    await fixture.whenStable();
    return { page, fixture };
  }

  it('CA2 : opération proposée par Pointéo, « À vérifier » avec l’écart', async () => {
    const { page } = await afficher({ operation: OPERATION, statut: 'A_VERIFIER', motif: 'ECART_MONTANT', ecart: 20, validation: null, lettrage: null, historique: [] });

    expect(texte(page.querySelector('.pastille'))).toBe('À vérifier');
    expect(texte(page.querySelector('.operation'))).toBe('26/11/2026 · VIR Traiteur Rousseau - Facture F-107');
    expect(texte(page.querySelector('.montant'))).toBe('1 480,00 €');
    expect(texte(page.querySelector('.motif'))).toBe('Écart de 20 €');
    expect(texte(page)).toContain("à valider dans l'onglet Banque");
  });

  it('RG3 : rapprochement validé par la comptable', async () => {
    const { page } = await afficher({
      operation: OPERATION,
      statut: 'RAPPROCHEE',
      motif: null,
      ecart: 0,
      validation: { validePar: 'Lucie Bernard', valideLe: '2026-11-30T09:00:00Z' },
      lettrage: null,
      historique: [],
    });

    expect(texte(page.querySelector('.pastille'))).toBe('Rapprochée');
    expect(page.querySelector('.motif')).toBeNull();
    expect(texte(page)).toContain('Rapprochement validé par Lucie Bernard le 30/11/2026');
  });

  it('aucune opération rapprochée, ou service indisponible', async () => {
    const { page: aucune } = await afficher({ operation: null, statut: null, motif: null, ecart: null, validation: null, lettrage: null, historique: [] });
    expect(texte(aucune)).toContain(MESSAGE_AUCUNE_OPERATION);

    const { page: erreur } = await afficher('erreur');
    expect(texte(erreur)).toContain(MESSAGE_RECONCILIATION_INDISPONIBLE);
  });

  // US-26 Lettrage
  const LETTRAGE: Lettrage = {
    etat: 'PARTIELLEMENT_PAYEE',
    montantPaye: 1480,
    resteDu: 20,
    tropVerse: 0,
    reference: 'bouchon-36',
    dateOperation: '2026-11-26',
    libelle: 'VIR Traiteur Rousseau - Facture F-107',
    lettrePar: 'Lucie Bernard',
    lettreLe: '2026-11-30T09:00:00Z',
    annulePar: null,
    annuleLe: null,
  };
  const LETTREE: ReconciliationFacture = {
    operation: OPERATION,
    statut: 'RAPPROCHEE',
    motif: null,
    ecart: 20,
    validation: { validePar: 'Lucie Bernard', valideLe: '2026-11-30T09:00:00Z' },
    lettrage: LETTRAGE,
    historique: [],
  };
  const ANNULEE: ReconciliationFacture = {
    operation: OPERATION,
    statut: 'A_VERIFIER',
    motif: 'ECART_MONTANT',
    ecart: 20,
    validation: null,
    lettrage: null,
    historique: [{ ...LETTRAGE, annulePar: 'Marc Petit', annuleLe: '2026-12-01T10:00:00Z' }],
  };
  const URL_ANNULATION = '/api/dossiers/42/factures/5/lettrage/annulation';

  it('US-26 CA2 : facture partiellement payée, avec le reste dû', async () => {
    const { page } = await afficher(LETTREE);

    expect(texte(page.querySelector('.etat-paiement'))).toBe('Partiellement payée · reste 20,00 €');
    expect(page.querySelector('.etat-paiement')?.getAttribute('data-etat')).toBe('PARTIELLEMENT_PAYEE');
    expect(texte(page)).toContain('Lettrée par Lucie Bernard le 30/11/2026 · paiement de 1 480,00 €');
    expect(page.querySelector('.historique')).toBeNull();
  });

  it('US-26 CA1 : facture payée, avec un éventuel trop-versé ; sans lettrage : « À payer »', async () => {
    const { page: payee } = await afficher({ ...LETTREE, lettrage: { ...LETTRAGE, etat: 'PAYEE', resteDu: 0, tropVerse: 6.4 } });
    expect(texte(payee.querySelector('.etat-paiement'))).toBe('Payée');
    expect(texte(payee)).toContain('Trop-versé de 6,40 €');

    const { page: aPayer } = await afficher({ ...LETTREE, validation: null, lettrage: null });
    expect(texte(aPayer.querySelector('.etat-paiement'))).toBe('À payer');
    expect(aPayer.querySelector('.paiement button')).toBeNull();
  });

  it('US-26 RG3 : annuler le lettrage après confirmation, puis historique', async () => {
    const confirmer = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);
    const { page, fixture } = await afficher(LETTREE);
    const bouton = page.querySelector<HTMLButtonElement>('.paiement button');
    expect(texte(bouton)).toBe('Annuler le lettrage');

    // Confirmation refusée : rien n'est envoyé.
    bouton?.click();
    expect(confirmer).toHaveBeenCalledWith(QUESTION_ANNULATION);
    http.expectNone(URL_ANNULATION);

    bouton?.click();
    const requete = http.expectOne(URL_ANNULATION);
    expect(requete.request.method).toBe('POST');
    requete.flush(ANNULEE);
    await fixture.whenStable();

    expect(texte(page.querySelector('.etat-paiement'))).toBe('À payer');
    expect(texte(page.querySelector('.historique'))).toBe(
      'Paiement de 1 480,00 € du 26/11/2026 · lettré par Lucie Bernard le 30/11/2026, annulé par Marc Petit le 01/12/2026',
    );
    expect(texte(page)).toContain("à valider dans l'onglet Banque");
    confirmer.mockRestore();
  });

  it('US-26 RG3 : annulation refusée -> message du backend, sinon message générique', async () => {
    const confirmer = vi.spyOn(window, 'confirm').mockReturnValue(true);
    const { page, fixture } = await afficher(LETTREE);
    const bouton = page.querySelector<HTMLButtonElement>('.paiement button');

    bouton?.click();
    http
      .expectOne(URL_ANNULATION)
      .flush({ message: "Cette facture n'a pas de lettrage en cours" }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(texte(page.querySelector('.alerte'))).toBe("Cette facture n'a pas de lettrage en cours");

    bouton?.click();
    http.expectOne(URL_ANNULATION).flush(null, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    expect(texte(page.querySelector('.alerte'))).toBe(MESSAGE_ANNULATION_IMPOSSIBLE);
    confirmer.mockRestore();
  });
});
