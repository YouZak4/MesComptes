package com.mescomptes.backend.importation;

import java.io.IOException;
import java.io.InputStream;

// Accès aux relevés fabriqués de src/test/resources/ofx, partagé par les tests du lecteur et de l'API
public final class RelevesDeTest {

    private RelevesDeTest() {
    }

    public static byte[] fichier(String nom) {
        try (InputStream in = RelevesDeTest.class.getResourceAsStream("/ofx/" + nom)) {
            if (in == null) throw new IllegalStateException("Relevé de test introuvable : " + nom);
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Relevé de test illisible : " + nom, e);
        }
    }
}
