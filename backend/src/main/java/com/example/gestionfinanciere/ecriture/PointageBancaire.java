package com.example.gestionfinanciere.ecriture;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.example.gestionfinanciere.compte.Compte;

// US-48 RG3 Pointage d'une ligne du compte 512 changé à la main (V33__rapprochement_bancaire.sql).
@Entity
@Table(name = "pointage_bancaire")
public class PointageBancaire {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "dossier_id", nullable = false)
	private Long dossierId;

	@Column(name = "ligne_ecriture_id", nullable = false)
	private Long ligneEcritureId;

	@Column(name = "pointee", nullable = false)
	private boolean pointee;

	@Column(name = "modifie_le", nullable = false)
	private Instant modifieLe;

	@ManyToOne(optional = false)
	@JoinColumn(name = "modifie_par_id", nullable = false)
	private Compte modifiePar;

	protected PointageBancaire() {
	}

	PointageBancaire(Long dossierId, Long ligneEcritureId) {
		this.dossierId = dossierId;
		this.ligneEcritureId = ligneEcritureId;
	}

	void pointer(boolean valeur, Instant le, Compte par) {
		pointee = valeur;
		modifieLe = le;
		modifiePar = par;
	}

	public Long getId() {
		return id;
	}

	public Long getDossierId() {
		return dossierId;
	}

	public Long getLigneEcritureId() {
		return ligneEcritureId;
	}

	public boolean isPointee() {
		return pointee;
	}

	public Instant getModifieLe() {
		return modifieLe;
	}

	public Compte getModifiePar() {
		return modifiePar;
	}

}
