import { Balance, GrandLivre, csvBalance, csvGrandLivre, dateFr, montantCsv, montantOuVide, nomFichierCsv, solde } from './etats.service';

const ESPACE = /\s/g;

describe('US-49, US-50 Mise en forme des montants et export CSV', () => {
  it('montants : vide pour 0, solde D / C, CSV à virgule, date française', () => {
    expect(montantOuVide(0)).toBe('');
    expect(montantOuVide(186.4).replace(ESPACE, ' ')).toBe('186,40 €');
    expect(solde(0.001).replace(ESPACE, ' ')).toBe('0,00 €');
    expect(solde(186.4).replace(ESPACE, ' ')).toBe('186,40 € D');
    expect(solde(-700).replace(ESPACE, ' ')).toBe('700,00 € C');
    expect(montantCsv(1234.5)).toBe('1234,50');
    expect(dateFr('2026-06-05')).toBe('05/06/2026');
    expect(nomFichierCsv('balance', 'boulangerie-dupont', '2026-06')).toBe('balance_boulangerie-dupont_2026-06.csv');
  });

  it('US-49 RG4, CA2 : grand livre en CSV, ouverture, mouvements, clôture et total ; champs spéciaux entre guillemets', () => {
    const grandLivre: GrandLivre = {
      periode: '2026-06',
      periodes: [],
      dossier: 'd',
      du: null,
      au: null,
      comptes: [
        {
          numero: '401',
          libelle: 'Fournisseurs; divers',
          soldeOuverture: -50,
          mouvements: [
            { date: '2026-06-12', piece: null, libelle: 'EDF "juin"', debit: 0, credit: 186.4, solde: -236.4 },
          ],
          totalDebit: 0,
          totalCredit: 186.4,
          soldeCloture: -236.4,
        },
        { numero: '607', libelle: null, soldeOuverture: 0, mouvements: [], totalDebit: 0, totalCredit: 0, soldeCloture: 0 },
      ],
      totalDebit: 0,
      totalCredit: 186.4,
    };
    expect(csvGrandLivre(grandLivre).split('\r\n')).toEqual([
      'Compte;Libellé du compte;Date;Pièce;Libellé;Débit;Crédit;Solde',
      '401;"Fournisseurs; divers";;;Solde d\'ouverture;;;-50,00',
      '401;"Fournisseurs; divers";12/06/2026;;"EDF ""juin""";0,00;186,40;-236,40',
      '401;"Fournisseurs; divers";;;Total et solde de clôture;0,00;186,40;-236,40',
      '607;;;;Solde d\'ouverture;;;0,00',
      '607;;;;Total et solde de clôture;0,00;0,00;0,00',
      ';;;;Total général;0,00;186,40;',
      '',
    ]);
  });

  it('US-50 RG4 : balance en CSV, comptes, sous-totaux de classe et total général', () => {
    const balance: Balance = {
      periode: '2026-06',
      periodes: [],
      dossier: 'd',
      classes: [
        {
          classe: '6',
          libelle: 'Comptes de charges',
          comptes: [
            { numero: '607', libelle: null, debit: 186.4, credit: 0, soldeDebiteur: 186.4, soldeCrediteur: 0 },
          ],
          debit: 186.4,
          credit: 0,
          soldeDebiteur: 186.4,
          soldeCrediteur: 0,
        },
      ],
      debit: 186.4,
      credit: 0,
      soldeDebiteur: 186.4,
      soldeCrediteur: 0,
      equilibree: false,
      ecart: 186.4,
    };
    expect(csvBalance(balance).split('\r\n')).toEqual([
      'Compte;Libellé;Total débit;Total crédit;Solde débiteur;Solde créditeur',
      '607;;186,40;0,00;186,40;0,00',
      'Classe 6;Sous-total Comptes de charges;186,40;0,00;186,40;0,00',
      ';Total général;186,40;0,00;186,40;0,00',
      '',
    ]);
  });
});
