package com.example.gestionfinanciere.compte;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

// US-17 RG1 Accès d'un compte dirigeant à une entreprise (V31__acces_espace_client.sql) ; un compte
// peut en avoir plusieurs. Dossier en simple numéro : le paquet dossier dépend déjà de compte.
@Entity
@Table(name = "acces_espace_client")
public class AccesEspaceClient {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(optional = false)
	@JoinColumn(name = "compte_id", nullable = false)
	private Compte compte;

	@Column(name = "dossier_id", nullable = false)
	private Long dossierId;

	@Column(name = "ajoute_le", nullable = false)
	private Instant ajouteLe;

	protected AccesEspaceClient() {
	}

	public AccesEspaceClient(Compte compte, Long dossierId, Instant ajouteLe) {
		this.compte = compte;
		this.dossierId = dossierId;
		this.ajouteLe = ajouteLe;
	}

	public Long getId() {
		return id;
	}

	public Compte getCompte() {
		return compte;
	}

	public Long getDossierId() {
		return dossierId;
	}

	public Instant getAjouteLe() {
		return ajouteLe;
	}

}
