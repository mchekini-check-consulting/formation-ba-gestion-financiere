package com.example.gestionfinanciere.ecriture;

import java.time.LocalDate;

/**
 * US-40 Résultat d'un export FEC, renvoyé à l'onglet « Export FEC ».
 * ecritures : nombre d'écritures exportées (0 : rien de nouveau sur la période, nomFichier et contenu vides) ;
 * ecrituresDesequilibrees : écritures de la période refusées par le contrôle d'équilibre, restées non exportées ;
 * operationsNonValidees : opérations bancaires de la période pas encore validées, donc sans écriture (RG3).
 */
public record ExportFec(LocalDate du, LocalDate au, String nomFichier, String contenu, int ecritures,
		int ecrituresDesequilibrees, int operationsNonValidees) {
}
