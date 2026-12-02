package com.example.gestionfinanciere.rapprochement;

import java.util.List;

// US-25 RG3 : « Valider les rapprochées » : nombre de rapprochements validés d'un coup et liste à jour.
public record ValidationGroupee(int nombre, List<VueRapprochement> rapprochements) {
}
