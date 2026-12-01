import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { EcritureService, ExportFec } from './ecriture.service';

const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';
const MESSAGE_INTROUVABLE = 'Dossier introuvable ou accès non autorisé';
export const MESSAGE_PERIODE = 'Indiquez une période valide : une date de début et une date de fin';
/** US-40 CA2 : tout a déjà été exporté. */
export const MESSAGE_RIEN = 'Aucune nouvelle écriture à exporter sur cette période';

/** « 42 écritures exportées dans 812345679FEC20260630.txt ». */
export function messageExporte(nombre: number, fichier: string): string {
  return `${pluriel(nombre, 'écriture exportée', 'écritures exportées')} dans ${fichier}`;
}

/** US-40 RG3 : opérations bancaires non validées, donc sans écriture. */
export function messageNonValidees(nombre: number): string {
  return nombre === 1
    ? '1 opération bancaire non validée sur la période n’est pas exportée : validez-la dans l’onglet Banque.'
    : `${nombre} opérations bancaires non validées sur la période ne sont pas exportées : validez-les dans l’onglet Banque.`;
}

/** Contrôle d'équilibre de l'US-30 relancé à l'export. */
export function messageDesequilibrees(nombre: number): string {
  return nombre === 1
    ? '1 écriture déséquilibrée n’est pas exportée : corrigez-la dans l’onglet Écritures.'
    : `${nombre} écritures déséquilibrées ne sont pas exportées : corrigez-les dans l’onglet Écritures.`;
}

function pluriel(nombre: number, singulier: string, plurielle: string): string {
  return `${nombre} ${nombre > 1 ? plurielle : singulier}`;
}

/** Date du jour au format des champs date (« 2026-06-12 »), à l'heure du poste. */
function iso(date: Date): string {
  const mois = String(date.getMonth() + 1).padStart(2, '0');
  const jour = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${mois}-${jour}`;
}

/** Fichier texte téléchargé tel quel (le FEC n'a pas d'en-tête d'encodage). */
export function telechargerTexte(nom: string, contenu: string): void {
  const adresse = URL.createObjectURL(new Blob([contenu], { type: 'text/plain;charset=utf-8' }));
  const lien = document.createElement('a');
  lien.href = adresse;
  lien.download = nom;
  lien.click();
  URL.revokeObjectURL(adresse);
}

/**
 * US-40 Onglet « Export FEC » du dossier : une période (le mois en cours par défaut), un bouton qui
 * télécharge le FEC des écritures jamais exportées (RG1, RG2, CA1, CA2), et ce qui n'est pas parti :
 * opérations bancaires non validées (RG3), écritures déséquilibrées.
 */
@Component({
  selector: 'app-export-fec',
  templateUrl: './export-fec.html',
  styleUrls: ['./grand-livre.scss', './export-fec.scss'],
})
export class ExportFecComponent {
  private readonly service = inject(EcritureService);
  readonly dossierId = input.required<number>();

  protected readonly du = signal(iso(new Date(new Date().getFullYear(), new Date().getMonth(), 1)));
  protected readonly au = signal(iso(new Date(new Date().getFullYear(), new Date().getMonth() + 1, 0)));
  protected readonly enCours = signal(false);
  protected readonly resultat = signal<ExportFec | null>(null);
  protected readonly erreur = signal<string | null>(null);

  exporter(): void {
    this.resultat.set(null);
    this.erreur.set(null);
    if (!this.du() || !this.au() || this.au() < this.du()) {
      this.erreur.set(MESSAGE_PERIODE);
      return;
    }
    this.enCours.set(true);
    this.service.exporterFec(this.dossierId(), this.du(), this.au()).subscribe({
      next: (resultat) => {
        this.enCours.set(false);
        this.resultat.set(resultat);
        if (resultat.nomFichier && resultat.contenu) {
          telechargerTexte(resultat.nomFichier, resultat.contenu);
        }
      },
      error: (err: HttpErrorResponse) => {
        this.enCours.set(false);
        this.erreur.set(this.message(err));
      },
    });
  }

  private message(err: HttpErrorResponse): string {
    if (err.status === 404) {
      return MESSAGE_INTROUVABLE;
    }
    return err.status === 400 && err.error?.message ? err.error.message : MESSAGE_INDISPONIBLE;
  }

  protected valeur(evenement: Event): string {
    return (evenement.target as HTMLInputElement).value;
  }

  protected exporte(r: ExportFec): string {
    return r.nomFichier ? messageExporte(r.ecritures, r.nomFichier) : MESSAGE_RIEN;
  }

  protected nonValidees(nombre: number): string {
    return messageNonValidees(nombre);
  }

  protected desequilibrees(nombre: number): string {
    return messageDesequilibrees(nombre);
  }
}
