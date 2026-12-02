package com.example.gestionfinanciere.ecriture;

// US-40 Corps de POST /dossiers/{id}/ecritures/export-fec : période, dates « 2026-06-01 » à « 2026-06-30 ».
public record DemandeExportFec(String du, String au) {
}
