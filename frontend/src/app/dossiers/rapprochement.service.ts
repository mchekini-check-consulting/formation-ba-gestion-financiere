import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { apiBase } from '../api';

/** US-25 RG2 : statut du rapprochement d'une opération bancaire. */
export type StatutRapprochement = 'RAPPROCHEE' | 'A_VERIFIER' | 'JUSTIFICATIF_MANQUANT';

/** RG2 : raison du statut « À vérifier ». */
export type MotifRapprochement = 'ECART_MONTANT' | 'TIERS_ABSENT' | 'FACTURE_A_VERIFIER';

/** La facture proposée par Pointéo, de quoi la reconnaître et l'ouvrir. */
export interface FactureProposee {
  id: number;
  sens: 'ACHAT' | 'VENTE';
  nomFichier: string;
  numeroFacture: string | null;
  nomTiers: string | null;
  dateEmission: string | null;
  montantTtc: number | null;
}

/** RG3 : qui a validé le rapprochement, et quand. */
export interface ValidationRapprochement {
  validePar: string;
  valideLe: string;
}

/**
 * US-25 Rapprochement d'une opération (par sa référence) : statut, motif et écart (facture − opération)
 * si « À vérifier », facture proposée (null si « Justificatif manquant »), validation (RG3).
 */
export interface Rapprochement {
  reference: string;
  statut: StatutRapprochement;
  motif: MotifRapprochement | null;
  ecart: number | null;
  facture: FactureProposee | null;
  validation: ValidationRapprochement | null;
}

/** RG3 : « Valider les rapprochées » : nombre validé d'un coup et liste à jour. */
export interface ValidationGroupee {
  nombre: number;
  rapprochements: Rapprochement[];
}

/** US-26 RG1, RG2 : état de paiement d'une facture lettrée. */
export type EtatPaiement = 'PAYEE' | 'PARTIELLEMENT_PAYEE';

/**
 * US-26 Lettrage d'une facture avec son paiement : état, reste dû et trop-versé (null si le montant TTC
 * n'est pas connu), le paiement, qui l'a lettré et, s'il est annulé (RG3), qui l'a annulé.
 */
export interface Lettrage {
  etat: EtatPaiement;
  montantPaye: number;
  resteDu: number | null;
  tropVerse: number | null;
  reference: string;
  dateOperation: string;
  libelle: string;
  lettrePar: string;
  lettreLe: string;
  annulePar: string | null;
  annuleLe: string | null;
}

/**
 * Bloc « Réconciliation » de la fiche facture ; operation null : aucune opération rapprochée.
 * US-26 : lettrage en cours (null : « À payer ») et lettrages annulés (RG3, du plus ancien au plus récent).
 */
export interface ReconciliationFacture {
  operation: { reference: string; date: string; libelle: string; montant: number } | null;
  statut: StatutRapprochement | null;
  motif: MotifRapprochement | null;
  ecart: number | null;
  validation: ValidationRapprochement | null;
  lettrage: Lettrage | null;
  historique: Lettrage[];
}

/** US-25 Rapprochement des opérations avec les factures : appels au backend (via le gateway). */
@Injectable({ providedIn: 'root' })
export class RapprochementService {
  private readonly http = inject(HttpClient);
  private readonly url = `${apiBase()}/dossiers`;

  lister(dossierId: number): Observable<Rapprochement[]> {
    return this.http.get<Rapprochement[]>(`${this.url}/${dossierId}/rapprochements`);
  }

  /** RG3 : valider la proposition d'une opération ; renvoie la ligne à jour. */
  valider(dossierId: number, reference: string): Observable<Rapprochement> {
    return this.http.post<Rapprochement>(
      `${this.url}/${dossierId}/rapprochements/${encodeURIComponent(reference)}/validation`,
      null,
    );
  }

  /** RG3 : valider d'un coup toutes les lignes « Rapprochée ». */
  validerRapprochees(dossierId: number): Observable<ValidationGroupee> {
    return this.http.post<ValidationGroupee>(`${this.url}/${dossierId}/rapprochements/validation`, null);
  }

  deLaFacture(dossierId: number | string, factureId: number | string): Observable<ReconciliationFacture> {
    return this.http.get<ReconciliationFacture>(`${this.url}/${dossierId}/factures/${factureId}/rapprochement`);
  }

  /** US-26 RG3 : annuler le lettrage de la facture (et son rapprochement) ; renvoie le bloc à jour. */
  /** US-26 : état de lettrage des factures lettrées du dossier (colonne « Lettrage » des listes). */
  lettrages(dossierId: number | string): Observable<EtatLettrageFacture[]> {
    return this.http.get<EtatLettrageFacture[]>(`${this.url}/${dossierId}/lettrages`);
  }

  annulerLettrage(dossierId: number | string, factureId: number | string): Observable<ReconciliationFacture> {
    return this.http.post<ReconciliationFacture>(
      `${this.url}/${dossierId}/factures/${factureId}/lettrage/annulation`,
      null,
    );
  }
}

/** US-26 : « Payée », « Partiellement payée · reste 20,00 € », ou « À payer » sans lettrage en cours. */
/** US-26 : une facture lettrée (une facture absente de la liste n'est pas lettrée). */
export interface EtatLettrageFacture {
  factureId: number;
  etat: EtatPaiement;
  resteDu: number | null;
}

/** Colonne « Lettrage » : « Lettrée », « Lettrée partiellement · reste X € » ou « Non lettrée ». */
export function texteLettrage(etat: EtatLettrageFacture | undefined): string {
  if (!etat) {
    return 'Non lettrée';
  }
  if (etat.etat === 'PAYEE' || etat.resteDu === null) {
    return 'Lettrée';
  }
  return `Lettrée partiellement · reste ${EUROS.format(etat.resteDu)}`;
}

export function texteEtatPaiement(lettrage: Lettrage | null): string {
  if (!lettrage) {
    return 'À payer';
  }
  if (lettrage.etat === 'PARTIELLEMENT_PAYEE') {
    return lettrage.resteDu === null
      ? 'Partiellement payée'
      : `Partiellement payée · reste ${EUROS.format(lettrage.resteDu)}`;
  }
  return 'Payée';
}

/** RG2 : libellés des statuts. */
export const LIBELLES_STATUT: Record<StatutRapprochement, string> = {
  RAPPROCHEE: 'Rapprochée',
  A_VERIFIER: 'À vérifier',
  JUSTIFICATIF_MANQUANT: 'Justificatif manquant',
};

const EUROS_ENTIERS = new Intl.NumberFormat('fr-FR', { style: 'currency', currency: 'EUR', maximumFractionDigits: 0 });
const EUROS = new Intl.NumberFormat('fr-FR', { style: 'currency', currency: 'EUR' });

/** CA2 : 20 -> « 20 € », 3.6 -> « 3,60 € » (toujours positif). */
export function formaterEcart(ecart: number): string {
  const valeur = Math.abs(ecart);
  return Number.isInteger(valeur) ? EUROS_ENTIERS.format(valeur) : EUROS.format(valeur);
}

/** RG2 : explication d'une ligne « À vérifier » (CA2 : « Écart de 20 € ») ; écart d'une ligne validée. */
export function texteMotif(r: { motif: MotifRapprochement | null; ecart: number | null }): string | null {
  switch (r.motif) {
    case 'ECART_MONTANT':
      return r.ecart === null ? 'Écart de montant' : `Écart de ${formaterEcart(r.ecart)}`;
    case 'TIERS_ABSENT':
      return 'Tiers absent du libellé';
    case 'FACTURE_A_VERIFIER':
      return 'Informations de la facture à vérifier';
    default:
      return r.ecart ? `Écart de ${formaterEcart(r.ecart)}` : null;
  }
}

/** Nom court de la facture proposée : numéro et tiers, sinon le nom du fichier. */
export function nomFacture(f: FactureProposee): string {
  const parties = [f.numeroFacture, f.nomTiers].filter((p): p is string => !!p);
  return parties.length > 0 ? parties.join(' · ') : f.nomFichier;
}

/** Compteurs par statut, pour l'en-tête de l'onglet Banque. */
export function compter(rapprochements: Rapprochement[]): Record<StatutRapprochement, number> {
  const compte: Record<StatutRapprochement, number> = { RAPPROCHEE: 0, A_VERIFIER: 0, JUSTIFICATIF_MANQUANT: 0 };
  for (const r of rapprochements) {
    compte[r.statut]++;
  }
  return compte;
}

/** RG3 : lignes « Rapprochée » proposées par Pointéo et pas encore validées. */
export function aValider(rapprochements: Rapprochement[]): number {
  return rapprochements.filter((r) => r.statut === 'RAPPROCHEE' && !r.validation).length;
}
