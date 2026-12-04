import { Totaux, Transaction, totaux } from '../dossiers/transaction.service';

/** US-62 RG3 : période des graphiques. */
export type Granularite = 'MOIS' | 'TRIMESTRE' | 'ANNEE';

export const GRANULARITES: { id: Granularite; libelle: string }[] = [
  { id: 'MOIS', libelle: 'Mois' },
  { id: 'TRIMESTRE', libelle: 'Trimestre' },
  { id: 'ANNEE', libelle: 'Année' },
];

/** RG1 : les 6 dernières périodes. */
export const NOMBRE_PERIODES = 6;
/** RG2 : tiers principaux affichés, les suivants sont regroupés dans « Autres ». */
export const TIERS_MAX = 5;
export const AUTRES = 'Autres';
export const SANS_TIERS = 'Sans tiers';
/** RG5 / CA3. */
export const MESSAGE_AUCUNE_TRANSACTION = 'Aucune transaction à afficher';
export const MESSAGE_AUCUNE_SORTIE = 'Aucune sortie sur cette période';

const MOIS_COURTS = [
  'janv.',
  'févr.',
  'mars',
  'avr.',
  'mai',
  'juin',
  'juil.',
  'août',
  'sept.',
  'oct.',
  'nov.',
  'déc.',
];

/** Totaux d'une période (mêmes calculs que la liste des transactions, US-61 RG3). */
export interface Periode {
  cle: string;
  libelle: string;
  nombre: number;
  totaux: Totaux;
}

/** RG2 : part d'un tiers dans les sorties de la période (part en %, arrondie). */
export interface PartTiers {
  tiers: string;
  montant: number;
  part: number;
}

function deuxChiffres(valeur: number): string {
  return String(valeur).padStart(2, '0');
}

/** « 2026-06-12 » ou « 2026-06 » -> « 2026-06 », « 2026-T2 » ou « 2026 ». */
export function clePeriode(date: string, granularite: Granularite): string {
  const annee = date.slice(0, 4);
  const mois = Number(date.slice(5, 7));
  if (granularite === 'MOIS') {
    return `${annee}-${deuxChiffres(mois)}`;
  }
  if (granularite === 'TRIMESTRE') {
    return `${annee}-T${Math.ceil(mois / 3)}`;
  }
  return annee;
}

/** RG1 : les clés des `nombre` dernières périodes jusqu'à celle du mois de référence, la plus ancienne d'abord. */
export function dernieresPeriodes(
  moisReference: string,
  granularite: Granularite,
  nombre = NOMBRE_PERIODES,
): string[] {
  const annee = Number(moisReference.slice(0, 4));
  const mois = Number(moisReference.slice(5, 7)) - 1;
  const cles: string[] = [];
  for (let recul = nombre - 1; recul >= 0; recul--) {
    if (granularite === 'MOIS') {
      const index = annee * 12 + mois - recul;
      cles.push(`${Math.floor(index / 12)}-${deuxChiffres((index % 12) + 1)}`);
    } else if (granularite === 'TRIMESTRE') {
      const index = annee * 4 + Math.floor(mois / 3) - recul;
      cles.push(`${Math.floor(index / 4)}-T${(index % 4) + 1}`);
    } else {
      cles.push(String(annee - recul));
    }
  }
  return cles;
}

/** « 2026-06 » -> « juin 2026 », « 2026-T2 » -> « T2 2026 », « 2026 » -> « 2026 ». */
export function libellePeriode(cle: string): string {
  const [annee, suite] = cle.split('-');
  if (!suite) {
    return annee;
  }
  return suite.startsWith('T') ? `${suite} ${annee}` : `${MOIS_COURTS[Number(suite) - 1]} ${annee}`;
}

/** RG1, RG3 : entrées et sorties de chacune des 6 dernières périodes. */
export function parPeriode(
  transactions: Transaction[],
  moisReference: string,
  granularite: Granularite,
): Periode[] {
  return dernieresPeriodes(moisReference, granularite).map((cle) => {
    const dansLaPeriode = transactions.filter((t) => clePeriode(t.date, granularite) === cle);
    return {
      cle,
      libelle: libellePeriode(cle),
      nombre: dansLaPeriode.length,
      totaux: totaux(dansLaPeriode),
    };
  });
}

/** RG2 : sorties de la période par tiers, les plus gros d'abord ; au-delà de 5 tiers, le reste dans « Autres ». */
export function repartitionSorties(
  transactions: Transaction[],
  cle: string,
  granularite: Granularite,
): PartTiers[] {
  const centimesParTiers = new Map<string, number>();
  for (const t of transactions) {
    if (t.sens === 'SORTIE' && clePeriode(t.date, granularite) === cle) {
      const tiers = t.tiers.trim() || SANS_TIERS;
      centimesParTiers.set(tiers, (centimesParTiers.get(tiers) ?? 0) + Math.round(t.montant * 100));
    }
  }
  const tries = [...centimesParTiers.entries()].sort(
    (a, b) => b[1] - a[1] || a[0].localeCompare(b[0], 'fr'),
  );
  const lignes = tries.slice(0, TIERS_MAX);
  const reste = tries.slice(TIERS_MAX).reduce((somme, [, centimes]) => somme + centimes, 0);
  if (reste > 0) {
    lignes.push([AUTRES, reste]);
  }
  const total = tries.reduce((somme, [, centimes]) => somme + centimes, 0);
  return lignes.map(([tiers, centimes]) => ({
    tiers,
    montant: centimes / 100,
    part: total === 0 ? 0 : Math.round((centimes * 100) / total),
  }));
}
