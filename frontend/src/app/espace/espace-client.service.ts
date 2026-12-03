import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { apiBase } from '../api';
import { Sens, Statut } from '../dossiers/facture.service';
import { Transaction } from '../dossiers/transaction.service';

/**
 * US-16 RG1 : une facture déposée par le dirigeant ; supprimable tant que le cabinet ne l'a pas
 * ouverte (RG2, RG3) ni traitée (US-51 RG5). US-51 CA1, CA2 : son statut et le motif de « À compléter ».
 */
export interface FactureDeposee {
  id: number;
  nomFichier: string;
  deposeeLe: string;
  sens: Sens;
  supprimable: boolean;
  statut: Statut;
  motif: string | null;
}

/** US-17 RG2 : une entreprise du sélecteur de l'espace client. */
export interface Entreprise {
  id: number;
  raisonSociale: string;
  siren: string;
}

/** Maquette « Espace client » : « Boulangerie Dupont » -> « BD ». */
export function initiales(raisonSociale: string): string {
  return raisonSociale
    .split(/\s+/)
    .filter((mot) => /^\p{L}/u.test(mot))
    .slice(0, 2)
    .map((mot) => mot[0].toUpperCase())
    .join('');
}

/** « 812345678 » -> « 812 345 678 ». */
export function sirenLisible(siren: string): string {
  return siren.replace(/(\d{3})(?=\d)/g, '$1 ');
}

/** US-15 RG1 : PDF, JPG ou PNG, 10 Mo maximum, 20 fichiers par dépôt. */
export const TAILLE_MAX = 10 * 1024 * 1024;
export const FICHIERS_MAX = 20;
export const MESSAGE_FORMAT = 'Format non accepté : PDF, JPG ou PNG uniquement';
export const MESSAGE_TAILLE = 'Fichier trop volumineux : 10 Mo maximum';
const TYPES = ['application/pdf', 'image/jpeg', 'image/png'];
const EXTENSION = /\.(pdf|jpe?g|png)$/i;

/**
 * Vérification avant l'envoi, pour répondre tout de suite : null si le fichier peut partir,
 * sinon le motif du refus. Le serveur revérifie le vrai type et la taille.
 */
export function refusAvantEnvoi(fichier: File): string | null {
  if (!TYPES.includes(fichier.type) && !EXTENSION.test(fichier.name)) {
    return MESSAGE_FORMAT;
  }
  if (fichier.size > TAILLE_MAX) {
    return MESSAGE_TAILLE;
  }
  return null;
}

/** Paramètres d'un appel : l'onglet, et l'entreprise sélectionnée s'il y en a une (US-17 RG3). */
function parametres(sens: Sens | null, entreprise: number | null): HttpParams {
  let params = new HttpParams();
  if (sens) {
    params = params.set('sens', sens);
  }
  return entreprise === null ? params : params.set('entreprise', entreprise);
}

/**
 * Espace client du dirigeant (US-15, US-38, US-16, US-17) : appels au backend (via le gateway).
 * Sans entreprise sélectionnée, le backend prend la première du dirigeant.
 */
@Injectable({ providedIn: 'root' })
export class EspaceClientService {
  private readonly http = inject(HttpClient);
  private readonly base = `${apiBase()}/espace-client`;
  private readonly url = `${this.base}/factures`;

  /** US-17 RG4 : entreprise sélectionnée, partagée par tous les écrans de l'espace client. */
  readonly entreprise = signal<number | null>(null);
  /** US-17 RG2 : les entreprises du dirigeant connecté (vide tant qu'elles ne sont pas chargées). */
  readonly entreprises = signal<Entreprise[]>([]);
  /** Entreprise affichée : celle choisie, sinon la première (celle que le backend prend par défaut). */
  readonly entrepriseAffichee = computed(() => {
    const liste = this.entreprises();
    return liste.find((e) => e.id === this.entreprise()) ?? liste[0] ?? null;
  });

  /**
   * Chargée par le menu à l'ouverture de l'espace. Une sélection d'une autre session (autre compte)
   * est oubliée ; sans la liste, pas de sélecteur et l'espace reste sur la première entreprise.
   */
  chargerEntreprises(): void {
    this.http.get<Entreprise[]>(`${this.base}/entreprises`).subscribe({
      next: (liste) => {
        this.entreprises.set(liste);
        const choisie = this.entreprise();
        if (choisie !== null && !liste.some((e) => e.id === choisie)) {
          this.entreprise.set(null);
        }
      },
      error: () => this.entreprises.set([]),
    });
  }

  lister(sens: Sens, entreprise: number | null = null): Observable<FactureDeposee[]> {
    return this.http.get<FactureDeposee[]>(this.url, { params: parametres(sens, entreprise) });
  }

  /** Un fichier par appel (US-15) : un fichier refusé n'empêche pas les autres (RG2). */
  deposer(sens: Sens, fichier: File, entreprise: number | null = null): Observable<FactureDeposee> {
    const corps = new FormData();
    corps.append('fichier', fichier, fichier.name);
    return this.http.post<FactureDeposee>(this.url, corps, { params: parametres(sens, entreprise) });
  }

  supprimer(id: number, entreprise: number | null = null): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`, { params: parametres(null, entreprise) });
  }

  /** US-61 : transactions de l'entreprise, en lecture seule, les plus récentes d'abord. */
  transactions(entreprise: number | null = null): Observable<Transaction[]> {
    return this.http.get<Transaction[]>(`${this.base}/transactions`, {
      params: parametres(null, entreprise),
    });
  }
}
