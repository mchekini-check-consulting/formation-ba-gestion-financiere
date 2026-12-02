import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { apiBase } from '../api';
import { Periode } from './ecriture.service';

/** US-48 RG3 : une ligne du compte 512 du mois. */
export interface LigneRapprochement {
  id: number;
  date: string;
  libelle: string;
  debit: number;
  credit: number;
  pointee: boolean;
}

/**
 * US-48 État de rapprochement d'un mois : solde du 512 au dernier jour du mois (RG2), lignes du 512
 * (RG3), mois rapproché (RG4). mois null : le dossier n'a encore aucune écriture.
 */
export interface RapprochementBancaire {
  mois: string | null;
  moisDisponibles: Periode[];
  finDeMois: string | null;
  solde512: number;
  soldeReleve: number | null;
  lignes: LigneRapprochement[];
  pointees: number;
  nonPointees: number;
  rapprocheLe: string | null;
  rapprochePar: string | null;
  exporte: boolean;
}

/** US-48 Routes du backend (RapprochementBancaireController). */
@Injectable({ providedIn: 'root' })
export class RapprochementBancaireService {
  private readonly http = inject(HttpClient);
  private readonly url = `${apiBase()}/dossiers`;

  private base(dossierId: number): string {
    return `${this.url}/${dossierId}/rapprochement-bancaire`;
  }

  consulter(dossierId: number, mois: string | null): Observable<RapprochementBancaire> {
    const params = mois ? new HttpParams().set('mois', mois) : new HttpParams();
    return this.http.get<RapprochementBancaire>(this.base(dossierId), { params });
  }

  pointer(dossierId: number, mois: string, ligneId: number, pointee: boolean): Observable<RapprochementBancaire> {
    return this.http.put<RapprochementBancaire>(`${this.base(dossierId)}/${mois}/lignes/${ligneId}`, { pointee });
  }

  marquer(dossierId: number, mois: string, soldeReleve: string): Observable<RapprochementBancaire> {
    return this.http.post<RapprochementBancaire>(`${this.base(dossierId)}/${mois}`, { soldeReleve });
  }

  rouvrir(dossierId: number, mois: string): Observable<RapprochementBancaire> {
    return this.http.delete<RapprochementBancaire>(`${this.base(dossierId)}/${mois}`);
  }
}

/** RG1 : « 15 231,01 € », « 15231.01 » ou « -120 » -> nombre ; null si ce n'est pas un montant. */
export function lireMontant(saisie: string): number | null {
  const texte = saisie.replace(/[\s  €]/g, '').replace(',', '.');
  return /^-?\d{1,12}(\.\d{1,2})?$/.test(texte) ? Number(texte) : null;
}

/** RG2 : écart = solde du relevé − solde du 512, arrondi au centime. */
export function ecart(soldeReleve: number, solde512: number): number {
  return Math.round((soldeReleve - solde512) * 100) / 100;
}

/** « 5 lignes pointées · 1 non pointée ». */
export function resumePointage(pointees: number, nonPointees: number): string {
  const p = `${pointees} ligne${pointees > 1 ? 's' : ''} pointée${pointees > 1 ? 's' : ''}`;
  return `${p} · ${nonPointees} non pointée${nonPointees > 1 ? 's' : ''}`;
}
