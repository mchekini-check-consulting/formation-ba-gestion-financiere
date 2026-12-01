import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { catchError, concatMap, from, map, of, toArray } from 'rxjs';
import { LIBELLES_STATUT, PASTILLES_STATUT, Sens, formaterDepot } from '../dossiers/facture.service';
import { SessionService } from '../session/session.service';
import {
  Entreprise,
  EspaceClientService,
  FICHIERS_MAX,
  FactureDeposee,
  refusAvantEnvoi,
} from './espace-client.service';

const MESSAGE_INDISPONIBLE = 'Le service est momentanément indisponible. Réessayez.';
export const MESSAGE_TROP_DE_FICHIERS = `Vous pouvez déposer ${FICHIERS_MAX} fichiers maximum à la fois`;
export const MESSAGE_SUPPRIMEE = 'Facture supprimée';

/** US-38 RG1 : le dirigeant choisit l'espace avant de déposer. */
export const ONGLETS_ESPACE: { sens: Sens; libelle: string }[] = [
  { sens: 'ACHAT', libelle: 'Factures fournisseurs (achats)' },
  { sens: 'VENTE', libelle: 'Factures clients (ventes)' },
];

export const MESSAGES_VIDE_ESPACE: Record<Sens, string> = {
  ACHAT: 'Aucune facture fournisseur déposée pour le moment',
  VENTE: 'Aucune facture client déposée pour le moment',
};

/** Un fichier refusé et son motif (US-15 RG2 : il n'empêche pas le dépôt des autres). */
export interface FichierRefuse {
  nom: string;
  motif: string;
}

interface ResultatDepot {
  message: string;
  refus: FichierRefuse[];
}

function factures(nombre: number): string {
  return nombre > 1 ? `${nombre} factures déposées` : `${nombre} facture déposée`;
}

/** US-15 CA1 « 1 facture déposée », CA2 motif du refus, CA3 « 2 factures déposées, 1 refusée ». */
export function resumeDepot(deposees: number, refus: FichierRefuse[]): string {
  if (refus.length === 0) {
    return factures(deposees);
  }
  if (deposees === 0 && refus.length === 1) {
    return refus[0].motif;
  }
  const refusees = refus.length > 1 ? `${refus.length} refusées` : '1 refusée';
  return `${deposees === 0 ? 'Aucune facture déposée' : factures(deposees)}, ${refusees}`;
}

/**
 * Espace client du dirigeant (page d'arrivée après la connexion, US-03 RG3) : US-15 déposer
 * ses factures fournisseurs, US-38 ses factures clients, US-16 suivre et supprimer ses dépôts.
 * US-17 : dès 2 entreprises, un sélecteur choisit celle dont on voit et dépose les factures.
 */
@Component({
  selector: 'app-espace-client',
  templateUrl: './espace-client.html',
  styleUrl: './espace-client.scss',
})
export class EspaceClient implements OnInit {
  private readonly session = inject(SessionService);
  private readonly espace = inject(EspaceClientService);

  protected readonly nom = computed(() => this.session.utilisateur()?.nomAffiche ?? '');
  protected readonly onglets = ONGLETS_ESPACE;
  protected readonly pastilles = PASTILLES_STATUT;
  protected readonly sens = signal<Sens>('ACHAT');
  /** US-17 RG2 : le sélecteur n'apparaît qu'à partir de 2 entreprises. */
  protected readonly entreprises = signal<Entreprise[]>([]);
  protected readonly plusieurs = computed(() => this.entreprises().length > 1);
  /** Entreprise affichée : celle choisie, sinon la première (celle que le backend prend par défaut). */
  protected readonly entrepriseAffichee = computed(() => {
    const liste = this.entreprises();
    return liste.find((e) => e.id === this.espace.entreprise()) ?? liste[0] ?? null;
  });
  protected readonly factures = signal<FactureDeposee[] | null>(null);
  protected readonly erreur = signal<string | null>(null);
  protected readonly envoiEnCours = signal(false);
  protected readonly survol = signal(false);
  protected readonly resultat = signal<ResultatDepot | null>(null);
  protected readonly aConfirmer = signal<number | null>(null);
  protected readonly messageSuppression = signal<string | null>(null);

  ngOnInit(): void {
    this.chargerEntreprises();
    this.charger();
  }

  private chargerEntreprises(): void {
    this.espace.entreprises().subscribe({
      next: (liste) => {
        this.entreprises.set(liste);
        // Sélection d'une autre session (autre compte) : on revient à la première entreprise.
        const choisie = this.espace.entreprise();
        if (choisie !== null && !liste.some((e) => e.id === choisie)) {
          this.espace.entreprise.set(null);
          this.charger();
        }
      },
      // Sans la liste, pas de sélecteur : l'espace reste utilisable sur la première entreprise.
      error: () => this.entreprises.set([]),
    });
  }

  /** US-17 RG3 : changer d'entreprise recharge ses factures ; les dépôts iront dans celle-ci. */
  choisirEntreprise(valeur: string): void {
    this.espace.entreprise.set(Number(valeur));
    this.resultat.set(null);
    this.messageSuppression.set(null);
    this.aConfirmer.set(null);
    this.charger();
  }

  choisir(sens: Sens): void {
    this.sens.set(sens);
    this.resultat.set(null);
    this.messageSuppression.set(null);
    this.aConfirmer.set(null);
    this.charger();
  }

  private charger(): void {
    const sens = this.sens();
    const entreprise = this.espace.entreprise();
    this.factures.set(null);
    this.erreur.set(null);
    this.espace.lister(sens, entreprise).subscribe({
      next: (liste) => {
        if (this.sens() === sens && this.espace.entreprise() === entreprise) {
          this.factures.set(liste);
        }
      },
      // 403 : le serveur explique le refus (ex. compte pas rattaché à un dossier) ; sinon message générique.
      error: (err: HttpErrorResponse) =>
        this.erreur.set(err.status === 403 && err.error?.message ? String(err.error.message) : MESSAGE_INDISPONIBLE),
    });
  }

  /** Bouton « Choisir des fichiers ». */
  choisirFichiers(champ: HTMLInputElement): void {
    this.deposer(Array.from(champ.files ?? []));
    champ.value = '';
  }

  survoler(evenement: DragEvent, dessus: boolean): void {
    evenement.preventDefault();
    this.survol.set(dessus);
  }

  /** Glisser-déposer (RG1). */
  lacher(evenement: DragEvent): void {
    evenement.preventDefault();
    this.survol.set(false);
    this.deposer(Array.from(evenement.dataTransfer?.files ?? []));
  }

  /** RG1 : 20 fichiers par dépôt ; RG2 : chaque fichier part seul, un refus n'empêche pas les autres. */
  deposer(fichiers: File[]): void {
    if (fichiers.length === 0 || this.envoiEnCours()) {
      return;
    }
    this.messageSuppression.set(null);
    if (fichiers.length > FICHIERS_MAX) {
      this.resultat.set({ message: MESSAGE_TROP_DE_FICHIERS, refus: [] });
      return;
    }
    const sens = this.sens();
    const entreprise = this.espace.entreprise();
    this.envoiEnCours.set(true);
    this.resultat.set(null);
    from(fichiers)
      .pipe(
        concatMap((fichier) => {
          const motif = refusAvantEnvoi(fichier);
          if (motif) {
            return of<FichierRefuse | null>({ nom: fichier.name, motif });
          }
          return this.espace.deposer(sens, fichier, entreprise).pipe(
            map(() => null),
            catchError((err: HttpErrorResponse) =>
              of<FichierRefuse | null>({
                nom: fichier.name,
                motif: err.status === 400 && err.error?.message ? String(err.error.message) : MESSAGE_INDISPONIBLE,
              }),
            ),
          );
        }),
        toArray(),
      )
      .subscribe((issues) => {
        const refus = issues.filter((issue): issue is FichierRefuse => issue !== null);
        const deposees = fichiers.length - refus.length;
        this.resultat.set({ message: resumeDepot(deposees, refus), refus });
        this.envoiEnCours.set(false);
        if (deposees > 0 && this.sens() === sens && this.espace.entreprise() === entreprise) {
          this.charger();
        }
      });
  }

  /** US-16 CA1 : « Supprimer », puis confirmer. */
  demanderSuppression(facture: FactureDeposee): void {
    this.aConfirmer.set(facture.id);
    this.messageSuppression.set(null);
  }

  annulerSuppression(): void {
    this.aConfirmer.set(null);
  }

  confirmerSuppression(facture: FactureDeposee): void {
    this.aConfirmer.set(null);
    this.espace.supprimer(facture.id, this.espace.entreprise()).subscribe({
      next: () => {
        this.factures.update((liste) => liste?.filter((f) => f.id !== facture.id) ?? liste);
        this.messageSuppression.set(MESSAGE_SUPPRIMEE);
      },
      error: (err: HttpErrorResponse) => {
        // US-16 RG3 : le cabinet l'a ouverte entre-temps ; la liste est rafraîchie.
        this.messageSuppression.set(
          [404, 409].includes(err.status) && err.error?.message ? String(err.error.message) : MESSAGE_INDISPONIBLE,
        );
        if ([404, 409].includes(err.status)) {
          this.charger();
        }
      },
    });
  }

  protected vide(): string {
    return MESSAGES_VIDE_ESPACE[this.sens()];
  }

  /** US-51 CA1 : « Traitée » ; CA2 : « À compléter : Facture illisible ». */
  protected statut(facture: FactureDeposee): string {
    const libelle = LIBELLES_STATUT[facture.statut];
    return facture.statut === 'A_COMPLETER' && facture.motif ? `${libelle} : ${facture.motif}` : libelle;
  }

  protected depot(facture: FactureDeposee): string {
    return formaterDepot(facture.deposeeLe);
  }
}
