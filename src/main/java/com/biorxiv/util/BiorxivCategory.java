package com.biorxiv.util;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * bioRxiv's fixed list of subject areas, in alphabetical order. {@link #value()} is the normalized form
 * ({@link CategoryUtils#normalize}) stored in {@code articles.category} and {@code subscriptions.category};
 * {@link #label()} is bioRxiv's own spelling, for display (bot menu buttons).
 * <p>
 * Epidemiology and clinical trials moved to medRxiv in 2019: older bioRxiv articles still carry them, so they are
 * known categories, but nothing new is posted there, so they are not offered for subscription.
 */
public enum BiorxivCategory {

    ANIMAL_BEHAVIOR_AND_COGNITION("Animal Behavior and Cognition"),
    BIOCHEMISTRY("Biochemistry"),
    BIOENGINEERING("Bioengineering"),
    BIOINFORMATICS("Bioinformatics"),
    BIOPHYSICS("Biophysics"),
    CANCER_BIOLOGY("Cancer Biology"),
    CELL_BIOLOGY("Cell Biology"),
    CLINICAL_TRIALS("Clinical Trials", false),
    DEVELOPMENTAL_BIOLOGY("Developmental Biology"),
    ECOLOGY("Ecology"),
    EPIDEMIOLOGY("Epidemiology", false),
    EVOLUTIONARY_BIOLOGY("Evolutionary Biology"),
    GENETICS("Genetics"),
    GENOMICS("Genomics"),
    IMMUNOLOGY("Immunology"),
    MICROBIOLOGY("Microbiology"),
    MOLECULAR_BIOLOGY("Molecular Biology"),
    NEUROSCIENCE("Neuroscience"),
    PALEONTOLOGY("Paleontology"),
    PATHOLOGY("Pathology"),
    PHARMACOLOGY_AND_TOXICOLOGY("Pharmacology and Toxicology"),
    PHYSIOLOGY("Physiology"),
    PLANT_BIOLOGY("Plant Biology"),
    SCIENTIFIC_COMMUNICATION_AND_EDUCATION("Scientific Communication and Education"),
    SYNTHETIC_BIOLOGY("Synthetic Biology"),
    SYSTEMS_BIOLOGY("Systems Biology"),
    ZOOLOGY("Zoology");

    private static final Map<String, BiorxivCategory> BY_VALUE = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(BiorxivCategory::value, Function.identity()));

    private static final List<BiorxivCategory> SUBSCRIBABLE = Arrays.stream(values())
            .filter(BiorxivCategory::acceptsNewPreprints)
            .toList();

    private final String value;
    private final String label;
    private final boolean acceptsNewPreprints;

    BiorxivCategory(String label) {
        this(label, true);
    }

    BiorxivCategory(String label, boolean acceptsNewPreprints) {
        this.value = CategoryUtils.normalize(label);
        this.label = label;
        this.acceptsNewPreprints = acceptsNewPreprints;
    }

    /** Normalized form, as stored in the database. */
    public String value() {
        return value;
    }

    /** bioRxiv's spelling, for display. */
    public String label() {
        return label;
    }

    /** {@code false} for categories bioRxiv no longer posts to (moved to medRxiv). */
    public boolean acceptsNewPreprints() {
        return acceptsNewPreprints;
    }

    /** Looks up a category in any spelling (normalized first); empty for {@code null}, blank or unknown input. */
    public static Optional<BiorxivCategory> find(String category) {
        String normalized = CategoryUtils.normalize(category);
        return normalized == null ? Optional.empty() : Optional.ofNullable(BY_VALUE.get(normalized));
    }

    /** Categories a user can subscribe to, in alphabetical order (the bot menu's buttons). */
    public static List<BiorxivCategory> subscribable() {
        return SUBSCRIBABLE;
    }
}
