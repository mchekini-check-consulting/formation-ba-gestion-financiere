package com.example.gestionfinanciere.ecriture;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.example.gestionfinanciere.compte.Compte;

// US-48 RG1, RG4 Mois rapproché d'un dossier (V33__rapprochement_bancaire.sql) et solde du relevé saisi.
@Entity
@Table(name = "rapprochement_bancaire")
public class RapprochementBancaire {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "dossier_id", nullable = false)
	private Long dossierId;

	// Premier jour du mois.
	@Column(name = "mois", nullable = false)
	private LocalDate mois;

	@Column(name = "solde_releve", nullable = false, precision = 14, scale = 2)
	private BigDecimal soldeReleve;

	@Column(name = "rapproche_le")
	private Instant rapprocheLe;

	@ManyToOne
	@JoinColumn(name = "rapproche_par_id")
	private Compte rapprochePar;

	protected RapprochementBancaire() {
	}

	RapprochementBancaire(Long dossierId, LocalDate mois) {
		this.dossierId = dossierId;
		this.mois = mois;
	}

	// RG4 : écart nul, le mois est « Rapproché ».
	void marquer(BigDecimal solde, Instant le, Compte par) {
		soldeReleve = solde;
		rapprocheLe = le;
		rapprochePar = par;
	}

	// RG4 : rouvert pour être modifié (le solde saisi est gardé).
	void rouvrir() {
		rapprocheLe = null;
		rapprochePar = null;
	}

	boolean estRapproche() {
		return rapprocheLe != null;
	}

	public Long getId() {
		return id;
	}

	public Long getDossierId() {
		return dossierId;
	}

	public LocalDate getMois() {
		return mois;
	}

	public BigDecimal getSoldeReleve() {
		return soldeReleve;
	}

	public Instant getRapprocheLe() {
		return rapprocheLe;
	}

	public Compte getRapprochePar() {
		return rapprochePar;
	}

}
