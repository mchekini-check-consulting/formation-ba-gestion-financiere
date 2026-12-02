package com.example.gestionfinanciere.rapprochement;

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

import com.example.gestionfinanciere.banque.Transaction;
import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.facture.Facture;

// US-25 RG3 Rapprochement validé par la comptable (V32__rapprochement.sql) : l'opération bancaire telle
// qu'elle était à la validation et sa facture.
@Entity
@Table(name = "rapprochement")
public class Rapprochement {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "dossier_id", nullable = false)
	private Long dossierId;

	@Column(name = "reference", nullable = false)
	private String reference;

	@Column(name = "date_operation", nullable = false)
	private LocalDate dateOperation;

	@Column(name = "libelle", nullable = false)
	private String libelle;

	@Column(name = "montant", nullable = false)
	private BigDecimal montant;

	@ManyToOne(optional = false)
	@JoinColumn(name = "facture_id", nullable = false)
	private Facture facture;

	@Column(name = "valide_le", nullable = false)
	private Instant valideLe;

	@ManyToOne(optional = false)
	@JoinColumn(name = "valide_par_id", nullable = false)
	private Compte validePar;

	protected Rapprochement() {
	}

	public Rapprochement(Long dossierId, Transaction transaction, Facture facture, Compte validePar,
			Instant valideLe) {
		this.dossierId = dossierId;
		this.reference = transaction.reference();
		this.dateOperation = transaction.date();
		this.libelle = transaction.libelle();
		this.montant = transaction.montant();
		this.facture = facture;
		this.validePar = validePar;
		this.valideLe = valideLe;
	}

	public Long getId() {
		return id;
	}

	public Long getDossierId() {
		return dossierId;
	}

	public String getReference() {
		return reference;
	}

	public LocalDate getDateOperation() {
		return dateOperation;
	}

	public String getLibelle() {
		return libelle;
	}

	public BigDecimal getMontant() {
		return montant;
	}

	public Facture getFacture() {
		return facture;
	}

	public Instant getValideLe() {
		return valideLe;
	}

	public Compte getValidePar() {
		return validePar;
	}

}
