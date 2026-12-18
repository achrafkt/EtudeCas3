package ma.etudecas3.client.model;

/**
 * Copie côté client du JSON renvoyé par service-voiture.
 */
public record CarDto(Long id, String marque, String modele, Integer annee, String immatriculation, Long clientId) {
}
