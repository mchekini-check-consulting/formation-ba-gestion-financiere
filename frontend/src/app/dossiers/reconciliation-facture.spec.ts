import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ReconciliationFacture } from './rapprochement.service';
import {
  BlocReconciliation,
  MESSAGE_AUCUNE_OPERATION,
  MESSAGE_RECONCILIATION_INDISPONIBLE,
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
    return page;
  }

  it('CA2 : opération proposée par Pointéo, « À vérifier » avec l’écart', async () => {
    const page = await afficher({ operation: OPERATION, statut: 'A_VERIFIER', motif: 'ECART_MONTANT', ecart: 20, validation: null });

    expect(texte(page.querySelector('.pastille'))).toBe('À vérifier');
    expect(texte(page.querySelector('.operation'))).toBe('26/11/2026 · VIR Traiteur Rousseau - Facture F-107');
    expect(texte(page.querySelector('.montant'))).toBe('1 480,00 €');
    expect(texte(page.querySelector('.motif'))).toBe('Écart de 20 €');
    expect(texte(page)).toContain("à valider dans l'onglet Banque");
  });

  it('RG3 : rapprochement validé par la comptable', async () => {
    const page = await afficher({
      operation: OPERATION,
      statut: 'RAPPROCHEE',
      motif: null,
      ecart: 0,
      validation: { validePar: 'Lucie Bernard', valideLe: '2026-11-30T09:00:00Z' },
    });

    expect(texte(page.querySelector('.pastille'))).toBe('Rapprochée');
    expect(page.querySelector('.motif')).toBeNull();
    expect(texte(page)).toContain('Rapprochement validé par Lucie Bernard le 30/11/2026');
  });

  it('aucune opération rapprochée, ou service indisponible', async () => {
    const aucune = await afficher({ operation: null, statut: null, motif: null, ecart: null, validation: null });
    expect(texte(aucune)).toContain(MESSAGE_AUCUNE_OPERATION);

    const erreur = await afficher('erreur');
    expect(texte(erreur)).toContain(MESSAGE_RECONCILIATION_INDISPONIBLE);
  });
});
