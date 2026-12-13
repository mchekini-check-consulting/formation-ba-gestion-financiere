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

import com.example.gestionfinanciere.compte.Compte;
import com.example.gestionfinanciere.facture.Facture;

// US-26 Lettrage d'une facture avec son paiement (V34__lettrage.sql) : l'opération bancaire de son
// rapprochement validé, telle qu'elle était au lettrage. RG3 : annulé = annuleLe rempli, la ligne reste.
@Entity
@Table(name = "lettrage")
public class Lettrage {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "dossier_id", nullable = false)
	private Long dossierId;

	@ManyToOne(optional = false)
	@JoinColumn(name = "facture_id", nullable = false)
	private Facture facture;

	@Column(name = "rapprochement_id")
	private Long rapprochementId;

	@Column(name = "reference", nullable = false)
	private String reference;

	@Column(name = "date_operation", nullable = false)
	private LocalDate dateOperation;

	@Column(name = "libelle", nullable = false)
	private String libelle;

	@Column(name = "montant_paye", nullable = false)
	private BigDecimal montantPaye;

	@Column(name = "lettre_le", nullable = false)
	private Instant lettreLe;

	@ManyToOne(optional = false)
	@JoinColumn(name = "lettre_par_id", nullable = false)
	private Compte lettrePar;

	@Column(name = "annule_le")
	private Instant annuleLe;

	@ManyToOne
	@JoinColumn(name = "annule_par_id")
	private Compte annulePar;

	protected Lettrage() {
	}

	// RG1 : le lettrage d'un rapprochement validé, par la même personne et au même moment.
	public Lettrage(Rapprochement rapprochement) {
		this.dossierId = rapprochement.getDossierId();
		this.facture = rapprochement.getFacture();
		this.rapprochementId = rapprochement.getId();
		this.reference = rapprochement.getReference();
		this.dateOperation = rapprochement.getDateOperation();
		this.libelle = rapprochement.getLibelle();
		this.montantPaye = rapprochement.getMontant();
		this.lettreLe = rapprochement.getValideLe();
		this.lettrePar = rapprochement.getValidePar();
	}

	// RG3 : l'annulation est gardée (auteur, date) ; le rapprochement d'origine est annulé avec.
	void annuler(Compte auteur, Instant le) {
		this.annuleLe = le;
		this.annulePar = auteur;
		this.rapprochementId = null;
	}

	public boolean estAnnule() {
		return annuleLe != null;
	}

	public Long getId() {
		return id;
	}

	public Long getDossierId() {
		return dossierId;
	}

	public Facture getFacture() {
		return facture;
	}

	public Long getRapprochementId() {
		return rapprochementId;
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

	public BigDecimal getMontantPaye() {
		return montantPaye;
	}

	public Instant getLettreLe() {
		return lettreLe;
	}

	public Compte getLettrePar() {
		return lettrePar;
	}

	public Instant getAnnuleLe() {
		return annuleLe;
	}

	public Compte getAnnulePar() {
		return annulePar;
	}

}
