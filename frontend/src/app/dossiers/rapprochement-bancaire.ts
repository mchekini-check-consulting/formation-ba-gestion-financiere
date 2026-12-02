import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { dateFr } from './etats.service';
import {
  LigneRapprochement,
  RapprochementBancaire,
  RapprochementBancaireService,
  ecart,
  lireMontant,
  resumePointage,
} from './rapprochement-bancaire.service';

const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';
/** Maquette « Erreur de saisie ». */
export const MESSAGE_SOLDE = 'Saisissez le solde du relevé, par exemple 15 231,01 €.';

const EUROS = new Intl.NumberFormat('fr-FR', { style: 'currency', currency: 'EUR' });
const NOMBRE = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

/**
 * US-48 Onglet « Rapprochement » du dossier, section « Contrôle du relevé bancaire · compte 512 »
 * de la maquette : mois et solde du relevé (RG1), solde du 512 et écart (RG2), lignes pointées ou non
 * (RG3), « Marquer comme rapproché » à écart nul, puis « Modifier le rapprochement » tant que les
 * écritures du mois ne sont pas exportées (RG4).
 */
@Component({
  selector: 'app-rapprochement-bancaire',
  templateUrl: './rapprochement-bancaire.html',
  styleUrl: './rapprochement-bancaire.scss',
})
export class RapprochementBancaireComponent implements OnInit {
  private readonly service = inject(RapprochementBancaireService);
  readonly dossierId = input.required<number>();

  protected readonly etat = signal<RapprochementBancaire | null>(null);
  protected readonly saisie = signal('');
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoi = signal(false);

  protected readonly libelleMois = computed(() => {
    const e = this.etat();
    return e?.moisDisponibles.find((m) => m.code === e.mois)?.libelle ?? '';
  });
  /** RG2 : null tant que le solde saisi n'est pas un montant. */
  protected readonly ecart = computed(() => {
    const e = this.etat();
    const releve = lireMontant(this.saisie());
    return e === null || releve === null ? null : ecart(releve, e.solde512);
  });
  protected readonly rapproche = computed(() => this.etat()?.rapprocheLe != null);
  protected readonly modifiable = computed(() => {
    const e = this.etat();
    return e !== null && !e.exporte && e.rapprocheLe === null;
  });
  /** RG4, CA1 : bouton actif seulement à 0,00 € d'écart. */
  protected readonly actif = computed(() => this.modifiable() && this.ecart() === 0 && !this.envoi());
  protected readonly resume = computed(() => {
    const e = this.etat();
    return e ? resumePointage(e.pointees, e.nonPointees) : '';
  });
  /** CA2 : les lignes non pointées expliquent l'écart. */
  protected readonly explication = computed(() => {
    const nonPointees = this.etat()?.lignes.filter((l) => !l.pointee) ?? [];
    if (nonPointees.length === 0) {
      return null;
    }
    if (nonPointees.length === 1) {
      const l = nonPointees[0];
      return `La ligne non pointée explique l'écart : ${l.libelle} du ${dateFr(l.date).slice(0, 5)} n'apparaît pas encore sur le relevé.`;
    }
    return `Les ${nonPointees.length} lignes non pointées expliquent l'écart : elles n'apparaissent pas encore sur le relevé.`;
  });
  /** Maquette « Mois rapproché ». */
  protected readonly messageRapproche = computed(() => {
    const e = this.etat();
    if (!e?.rapprocheLe) {
      return null;
    }
    const le = new Date(e.rapprocheLe).toLocaleDateString('fr-FR');
    const par = e.rapprochePar ? ` par ${e.rapprochePar}` : '';
    return `${this.libelleMois()} est rapproché le ${le}${par}. Les lignes pointées ne sont plus modifiables.`;
  });

  ngOnInit(): void {
    this.charger(null);
  }

  charger(mois: string | null): void {
    this.erreur.set(null);
    this.service.consulter(this.dossierId(), mois).subscribe({
      next: (etat) => this.afficher(etat),
      error: () => this.erreur.set(MESSAGE_INDISPONIBLE),
    });
  }

  private afficher(etat: RapprochementBancaire): void {
    this.etat.set(etat);
    this.saisie.set(etat.soldeReleve === null ? '' : NOMBRE.format(etat.soldeReleve).replace(/ /g, ' '));
  }

  /** RG3 : cocher ou décocher « Pointer ». */
  pointer(ligne: LigneRapprochement, pointee: boolean): void {
    const e = this.etat();
    if (!e?.mois) {
      return;
    }
    this.erreur.set(null);
    this.service.pointer(this.dossierId(), e.mois, ligne.id, pointee).subscribe({
      next: (etat) => this.etat.set(etat),
      error: (erreur: unknown) => {
        this.erreur.set(message(erreur));
        this.etat.set({ ...e });
      },
    });
  }

  /** RG4, CA1, CA3 : « Marquer comme rapproché ». */
  marquer(): void {
    const e = this.etat();
    if (!e?.mois || !this.modifiable() || this.envoi()) {
      return;
    }
    if (lireMontant(this.saisie()) === null) {
      this.erreur.set(MESSAGE_SOLDE);
      return;
    }
    this.erreur.set(null);
    this.envoi.set(true);
    this.service.marquer(this.dossierId(), e.mois, this.saisie()).subscribe({
      next: (etat) => {
        this.envoi.set(false);
        this.afficher(etat);
      },
      error: (erreur: unknown) => {
        this.envoi.set(false);
        this.erreur.set(message(erreur));
      },
    });
  }

  /** RG4 : rouvrir le mois pour le modifier. */
  rouvrir(): void {
    const e = this.etat();
    if (!e?.mois) {
      return;
    }
    this.erreur.set(null);
    this.service.rouvrir(this.dossierId(), e.mois).subscribe({
      next: (etat) => this.afficher(etat),
      error: (erreur: unknown) => this.erreur.set(message(erreur)),
    });
  }

  protected valeur(evenement: Event): string {
    return (evenement.target as HTMLInputElement).value;
  }

  protected coche(evenement: Event): boolean {
    return (evenement.target as HTMLInputElement).checked;
  }

  protected montant(valeur: number): string {
    return valeur === 0 ? '' : NOMBRE.format(valeur);
  }

  protected euros(valeur: number): string {
    return EUROS.format(valeur);
  }

  protected date(valeur: string): string {
    return dateFr(valeur);
  }
}

/** CA3 : message renvoyé par le backend (« Impossible : écart restant de 300,00 € »). */
function message(erreur: unknown): string {
  if (erreur instanceof HttpErrorResponse && typeof erreur.error?.message === 'string' && erreur.status < 500) {
    return erreur.error.message;
  }
  return MESSAGE_INDISPONIBLE;
}
