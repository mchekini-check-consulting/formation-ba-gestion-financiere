import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { apiBase } from '../api';
import { Periode } from './ecriture.service';

/** US-49 RG2 : ligne d'écriture d'un compte, avec le solde progressif (positif = débiteur). */
export interface Mouvement {
  date: string;
  piece: string | null;
  libelle: string;
  debit: number;
  credit: number;
  solde: number;
}

/** US-49 RG2 : un compte du grand livre ; soldes positifs = débiteurs, négatifs = créditeurs. */
export interface CompteGrandLivre {
  numero: string;
  libelle: string | null;
  soldeOuverture: number;
  mouvements: Mouvement[];
  totalDebit: number;
  totalCredit: number;
  soldeCloture: number;
}

/** US-49 Grand livre d'une période ; periode null : aucune écriture dans le dossier. */
export interface GrandLivre {
  periode: string | null;
  periodes: Periode[];
  dossier: string;
  du: string | null;
  au: string | null;
  comptes: CompteGrandLivre[];
  totalDebit: number;
  totalCredit: number;
}

/** US-50 RG1 : un compte de la balance. */
export interface LigneBalance {
  numero: string;
  libelle: string | null;
  debit: number;
  credit: number;
  soldeDebiteur: number;
  soldeCrediteur: number;
}

/** US-50 RG2 : une classe de comptes et son sous-total. */
export interface ClasseBalance {
  classe: string;
  libelle: string;
  comptes: LigneBalance[];
  debit: number;
  credit: number;
  soldeDebiteur: number;
  soldeCrediteur: number;
}

/** US-50 Balance générale d'une période ; RG3 : equilibree, sinon ecart. */
export interface Balance {
  periode: string | null;
  periodes: Periode[];
  dossier: string;
  classes: ClasseBalance[];
  debit: number;
  credit: number;
  soldeDebiteur: number;
  soldeCrediteur: number;
  equilibree: boolean;
  ecart: number;
}

/** US-59 RG4 : une ligne d'écriture d'un tiers. */
export interface MouvementTiers {
  date: string;
  piece: string | null;
  libelle: string;
  debit: number;
  credit: number;
}

/** US-59 RG1, RG2 : un tiers (« 401EDF ») et ses totaux de la période. */
export interface CompteTiers {
  compte: string;
  tiers: string;
  debit: number;
  credit: number;
  soldeDebiteur: number;
  soldeCrediteur: number;
  ecritures: MouvementTiers[];
}

/** US-59 fournisseurs (401), US-60 clients (411). */
export type TypeTiers = 'fournisseur' | 'client';

/** US-59 Balance fournisseur (racine 401) ou US-60 balance client (racine 411) ; periode null : aucune écriture dans le dossier. */
export interface BalanceTiers {
  periode: string | null;
  periodes: Periode[];
  dossier: string;
  racine: string;
  comptes: CompteTiers[];
  debit: number;
  credit: number;
  soldeDebiteur: number;
  soldeCrediteur: number;
}

/** US-49, US-50 Grand livre et balance d'un dossier : appels au backend (via le gateway). */
@Injectable({ providedIn: 'root' })
export class EtatsService {
  private readonly http = inject(HttpClient);
  private readonly url = `${apiBase()}/dossiers`;

  /** US-49 RG3 : période (le mois le plus récent par défaut), compte ou plage de comptes (tous par défaut). */
  grandLivre(dossierId: number, periode: string | null, du: string, au: string): Observable<GrandLivre> {
    let params = new HttpParams();
    if (periode) {
      params = params.set('periode', periode);
    }
    if (du.trim()) {
      params = params.set('du', du.trim());
    }
    if (au.trim()) {
      params = params.set('au', au.trim());
    }
    return this.http.get<GrandLivre>(`${this.url}/${dossierId}/grand-livre`, { params });
  }

  /** US-50 : balance de la période (le mois le plus récent par défaut). */
  balance(dossierId: number, periode: string | null): Observable<Balance> {
    const params = periode ? new HttpParams().set('periode', periode) : undefined;
    return this.http.get<Balance>(`${this.url}/${dossierId}/balance`, { params });
  }

  /** US-59 : balance fournisseur, US-60 : balance client, de la période (le mois le plus récent par défaut). */
  balanceTiers(dossierId: number, tiers: TypeTiers, periode: string | null): Observable<BalanceTiers> {
    const params = periode ? new HttpParams().set('periode', periode) : undefined;
    return this.http.get<BalanceTiers>(`${this.url}/${dossierId}/balance-${tiers}`, { params });
  }
}

const EUROS = new Intl.NumberFormat('fr-FR', { style: 'currency', currency: 'EUR' });

/** 186.4 -> « 186,40 € » ; 0 -> vide (colonnes débit / crédit). */
export function montantOuVide(valeur: number): string {
  return valeur === 0 ? '' : EUROS.format(valeur);
}

/** Solde signé -> « 186,40 € D » (débiteur), « 700,00 € C » (créditeur), « 0,00 € ». */
export function solde(valeur: number): string {
  if (Math.round(valeur * 100) === 0) {
    return EUROS.format(0);
  }
  return `${EUROS.format(Math.abs(valeur))} ${valeur > 0 ? 'D' : 'C'}`;
}

/** RG4 : montant CSV, virgule décimale, sans séparateur de milliers : 1234.5 -> « 1234,50 ». */
export function montantCsv(valeur: number): string {
  return valeur.toFixed(2).replace('.', ',');
}

/** « 2026-06-05 » -> « 05/06/2026 ». */
export function dateFr(date: string): string {
  const [annee, mois, jour] = date.split('-');
  return `${jour}/${mois}/${annee}`;
}

// Champ CSV : entre guillemets s'il contient « ; », un guillemet ou un retour à la ligne.
function champ(valeur: string): string {
  return /[;"\n\r]/.test(valeur) ? `"${valeur.replace(/"/g, '""')}"` : valeur;
}

function ligneCsv(valeurs: string[]): string {
  return valeurs.map(champ).join(';');
}

/** US-49 RG4, CA2 : grand livre en CSV (séparateur « ; », montants avec virgule), mêmes lignes et totaux. */
export function csvGrandLivre(grandLivre: GrandLivre): string {
  const lignes = [ligneCsv(['Compte', 'Libellé du compte', 'Date', 'Pièce', 'Libellé', 'Débit', 'Crédit', 'Solde'])];
  for (const c of grandLivre.comptes) {
    const libelle = c.libelle ?? '';
    lignes.push(ligneCsv([c.numero, libelle, '', '', "Solde d'ouverture", '', '', montantCsv(c.soldeOuverture)]));
    for (const m of c.mouvements) {
      lignes.push(
        ligneCsv([
          c.numero,
          libelle,
          dateFr(m.date),
          m.piece ?? '',
          m.libelle,
          montantCsv(m.debit),
          montantCsv(m.credit),
          montantCsv(m.solde),
        ]),
      );
    }
    lignes.push(
      ligneCsv([
        c.numero,
        libelle,
        '',
        '',
        'Total et solde de clôture',
        montantCsv(c.totalDebit),
        montantCsv(c.totalCredit),
        montantCsv(c.soldeCloture),
      ]),
    );
  }
  lignes.push(ligneCsv(['', '', '', '', 'Total général', montantCsv(grandLivre.totalDebit), montantCsv(grandLivre.totalCredit), '']));
  return lignes.join('\r\n') + '\r\n';
}

/** US-50 RG4 : balance en CSV, mêmes lignes, sous-totaux de classe et total général. */
export function csvBalance(balance: Balance): string {
  const montants = (t: { debit: number; credit: number; soldeDebiteur: number; soldeCrediteur: number }) =>
    [t.debit, t.credit, t.soldeDebiteur, t.soldeCrediteur].map(montantCsv);
  const lignes = [ligneCsv(['Compte', 'Libellé', 'Total débit', 'Total crédit', 'Solde débiteur', 'Solde créditeur'])];
  for (const classe of balance.classes) {
    for (const c of classe.comptes) {
      lignes.push(ligneCsv([c.numero, c.libelle ?? '', ...montants(c)]));
    }
    lignes.push(ligneCsv([`Classe ${classe.classe}`, `Sous-total ${classe.libelle}`, ...montants(classe)]));
  }
  lignes.push(ligneCsv(['', 'Total général', ...montants(balance)]));
  return lignes.join('\r\n') + '\r\n';
}

/** US-59 RG4 : balance fournisseur en CSV, une ligne par tiers puis le total général. */
export function csvBalanceTiers(balance: BalanceTiers): string {
  const montants = (t: { debit: number; credit: number; soldeDebiteur: number; soldeCrediteur: number }) =>
    [t.debit, t.credit, t.soldeDebiteur, t.soldeCrediteur].map(montantCsv);
  const lignes = [ligneCsv(['Compte', 'Tiers', 'Débit', 'Crédit', 'Solde débiteur', 'Solde créditeur'])];
  for (const c of balance.comptes) {
    lignes.push(ligneCsv([c.compte, c.tiers, ...montants(c)]));
  }
  lignes.push(ligneCsv(['', 'Total général', ...montants(balance)]));
  return lignes.join('\r\n') + '\r\n';
}

/** US-59 RG2 : solde d'un tiers, « 2 450,00 C » (créditeur), « 186,40 D » (débiteur) ou « 0,00 ». */
export function soldeTiers(soldeDebiteur: number, soldeCrediteur: number): string {
  const nombre = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  if (Math.round(soldeCrediteur * 100) > 0) {
    return `${nombre.format(soldeCrediteur)} C`;
  }
  if (Math.round(soldeDebiteur * 100) > 0) {
    return `${nombre.format(soldeDebiteur)} D`;
  }
  return nombre.format(0);
}

/** RG4 : « grand-livre_boulangerie-dupont_2026-06.csv », « balance_boulangerie-dupont_2026-06.csv ». */
export function nomFichierCsv(
  etat: 'grand-livre' | 'balance' | 'balance-fournisseur' | 'balance-client',
  dossier: string, periode: string): string {
  return `${etat}_${dossier}_${periode}.csv`;
}

/** Téléchargement d'un CSV lisible par Excel (UTF-8 avec BOM, pour les accents). */
export function telechargerCsv(nom: string, contenu: string): void {
  const adresse = URL.createObjectURL(new Blob(['﻿', contenu], { type: 'text/csv;charset=utf-8' }));
  const lien = document.createElement('a');
  lien.href = adresse;
  lien.download = nom;
  lien.click();
  URL.revokeObjectURL(adresse);
}
