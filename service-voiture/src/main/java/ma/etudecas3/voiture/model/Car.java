package ma.etudecas3.voiture.model;

/**
 * Voiture renvoyée par l'API. Payload volontairement petit (< 1 Ko).
 */
public record Car(Long id, String marque, String modele, Integer annee, String immatriculation, Long clientId) {
}
