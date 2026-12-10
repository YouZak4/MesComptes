package com.mescomptes.backend.config;

import jakarta.servlet.MultipartConfigElement;
import org.springframework.boot.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

/**
 * Fichiers envoyés (relevés bancaires) : limités à 1 Mo et gardés en mémoire, jamais écrits sur disque (ADR 0010).
 * <p>
 * Par défaut, Tomcat écrit chaque fichier reçu dans un dossier temporaire le temps de la requête. Le seuil
 * d'écriture est ici au-dessus de la taille maximale : un fichier accepté reste toujours en mémoire.
 * Défini dans le code plutôt que dans application.properties, qui n'est pas versionné.
 */
@Configuration
public class MultipartConfig {

    @Bean
    public MultipartConfigElement multipartConfigElement() {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofMegabytes(1));
        factory.setMaxRequestSize(DataSize.ofMegabytes(2));
        factory.setFileSizeThreshold(DataSize.ofMegabytes(2));
        return factory.createMultipartConfig();
    }
}
