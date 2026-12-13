import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  Rapprochement,
  RapprochementService,
  aValider,
  compter,
  formaterEcart,
  nomFacture,
  texteEtatPaiement,
  texteLettrage,
  texteMotif,
} from './rapprochement.service';

/** Espaces insécables du format français -> espaces simples. */
function simple(texte: string | null): string | null {
  return texte?.replace(/\s+/g, ' ') ?? null;
}

const FACTURE = {
  id: 7,
  sens: 'ACHAT' as const,
  nomFichier: 'edf.pdf',
  numeroFacture: null,
  nomTiers: null,
  dateEmission: null,
  montantTtc: null,
};

describe('US-25 Rapprochement : appels au backend', () => {
  let http: HttpTestingController;
  let service: RapprochementService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    service = TestBed.inject(RapprochementService);
  });

  afterEach(() => http.verify());

  it('lister, valider une opération, valider les rapprochées, fiche facture', () => {
    service.lister(42).subscribe();
    expect(http.expectOne('/api/dossiers/42/rapprochements').request.method).toBe('GET');

    service.valider(42, 'bouchon 1/2').subscribe();
    expect(http.expectOne('/api/dossiers/42/rapprochements/bouchon%201%2F2/validation').request.method).toBe('POST');

    service.validerRapprochees(42).subscribe();
    expect(http.expectOne('/api/dossiers/42/rapprochements/validation').request.method).toBe('POST');

    service.deLaFacture('42', 5).subscribe();
    expect(http.expectOne('/api/dossiers/42/factures/5/rapprochement').request.method).toBe('GET');

    service.annulerLettrage('42', 5).subscribe();
    expect(http.expectOne('/api/dossiers/42/factures/5/lettrage/annulation').request.method).toBe('POST');

    service.lettrages(42).subscribe();
    expect(http.expectOne('/api/dossiers/42/lettrages').request.method).toBe('GET');
  });
});

describe('US-25 Rapprochement : textes affichés', () => {
  it('CA2 : « Écart de 20 € » ; écart avec centimes ; autres motifs', () => {
    expect(simple(texteMotif({ motif: 'ECART_MONTANT', ecart: 20 }))).toBe('Écart de 20 €');
    expect(simple(texteMotif({ motif: 'ECART_MONTANT', ecart: -3.6 }))).toBe('Écart de 3,60 €');
    expect(texteMotif({ motif: 'ECART_MONTANT', ecart: null })).toBe('Écart de montant');
    expect(texteMotif({ motif: 'TIERS_ABSENT', ecart: 0 })).toBe('Tiers absent du libellé');
    expect(texteMotif({ motif: 'FACTURE_A_VERIFIER', ecart: 0 })).toBe('Informations de la facture à vérifier');
    // Rapprochement validé malgré un écart : l'écart reste affiché.
    expect(simple(texteMotif({ motif: null, ecart: 1480 }))).toBe('Écart de 1 480 €');
    expect(texteMotif({ motif: null, ecart: 0 })).toBeNull();
    expect(texteMotif({ motif: null, ecart: null })).toBeNull();
    expect(simple(formaterEcart(0.5))).toBe('0,50 €');
  });

  it('US-26 : état de paiement affiché', () => {
    const lettrage = {
      etat: 'PAYEE' as const,
      montantPaye: 186.4,
      resteDu: 0,
      tropVerse: 0,
      reference: 'bouchon-22',
      dateOperation: '2026-06-14',
      libelle: 'PRLV SEPA EDF',
      lettrePar: 'Lucie Bernard',
      lettreLe: '2026-06-21T09:00:00Z',
      annulePar: null,
      annuleLe: null,
    };
    expect(texteEtatPaiement(null)).toBe('À payer');
    expect(texteEtatPaiement(lettrage)).toBe('Payée');
    expect(simple(texteEtatPaiement({ ...lettrage, etat: 'PARTIELLEMENT_PAYEE', resteDu: 20 }))).toBe(
      'Partiellement payée · reste 20,00 €',
    );
    expect(texteEtatPaiement({ ...lettrage, etat: 'PARTIELLEMENT_PAYEE', resteDu: null })).toBe('Partiellement payée');
  });

  it('US-26 : texte de la colonne « Lettrage »', () => {
    expect(texteLettrage(undefined)).toBe('Non lettrée');
    expect(texteLettrage({ factureId: 1, etat: 'PAYEE', resteDu: 0 })).toBe('Lettrée');
    expect(texteLettrage({ factureId: 2, etat: 'PARTIELLEMENT_PAYEE', resteDu: null })).toBe('Lettrée');
    expect(texteLettrage({ factureId: 3, etat: 'PARTIELLEMENT_PAYEE', resteDu: 20 }).replace(/\s/g, ' ')).toBe(
      'Lettrée partiellement · reste 20,00 €',
    );
  });

  it('nom de la facture : numéro et tiers, sinon le fichier', () => {
    expect(nomFacture(FACTURE)).toBe('edf.pdf');
    expect(nomFacture({ ...FACTURE, numeroFacture: 'F-107' })).toBe('F-107');
    expect(nomFacture({ ...FACTURE, numeroFacture: 'F-107', nomTiers: 'EDF' })).toBe('F-107 · EDF');
  });

  it('compteurs par statut et lignes « Rapprochée » à valider', () => {
    const ligne = (statut: Rapprochement['statut'], valide = false): Rapprochement => ({
      reference: statut,
      statut,
      motif: null,
      ecart: null,
      facture: null,
      validation: valide ? { validePar: 'Lucie Bernard', valideLe: '2026-06-21T09:00:00Z' } : null,
    });
    const liste = [ligne('RAPPROCHEE'), ligne('RAPPROCHEE', true), ligne('A_VERIFIER'), ligne('JUSTIFICATIF_MANQUANT')];
    expect(compter(liste)).toEqual({ RAPPROCHEE: 2, A_VERIFIER: 1, JUSTIFICATIF_MANQUANT: 1 });
    expect(aValider(liste)).toBe(1);
  });
});
