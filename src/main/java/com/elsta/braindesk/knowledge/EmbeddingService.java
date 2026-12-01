package com.elsta.braindesk.knowledge;

import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.OnnxEmbeddingModel;
import dev.langchain4j.model.embedding.onnx.PoolingMode;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Local multilingual sentence embeddings (multilingual-e5-small, ONNX, 384 dimensions).
 * <p>
 * Runs inside the JVM – no text leaves the server and no API key is needed. Works across languages:
 * a Bosnian question finds a German article. If the model files are missing (e.g. in dev without download),
 * {@link #isAvailable()} is false and search falls back to PostgreSQL full text search.
 * <p>
 * e5 models expect the prefixes {@code "query: "} and {@code "passage: "}.
 */
@ApplicationScoped
public class EmbeddingService {

    private static final Logger LOG = Logger.getLogger(EmbeddingService.class);
    public static final int DIMENSIONS = 384;

    @ConfigProperty(name = "braindesk.embeddings.model-dir", defaultValue = "models/multilingual-e5-small")
    String modelDir;

    @ConfigProperty(name = "braindesk.embeddings.enabled", defaultValue = "true")
    boolean enabled;

    private volatile EmbeddingModel model;
    private volatile boolean unavailable;

    public boolean isAvailable() {
        return model() != null;
    }

    public float[] query(String text) {
        return embed("query: " + clean(text));
    }

    public float[] passage(String text) {
        return embed("passage: " + clean(text));
    }

    /** pgvector literal, e.g. {@code [0.1,0.2,...]}; bind it with {@code cast(:v as vector)}. */
    public static String toSql(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }

    private float[] embed(String text) {
        EmbeddingModel m = model();
        if (m == null) {
            throw new IllegalStateException("Embedding model not available");
        }
        return m.embed(text).content().vector();
    }

    private EmbeddingModel model() {
        if (model != null || unavailable) {
            return model;
        }
        synchronized (this) {
            if (model != null || unavailable) {
                return model;
            }
            if (!enabled) {
                unavailable = true;
                LOG.info("Semantic search disabled (braindesk.embeddings.enabled=false)");
                return null;
            }
            Path dir = Path.of(modelDir);
            Path onnx = dir.resolve("model.onnx");
            Path tokenizer = dir.resolve("tokenizer.json");
            if (!Files.isReadable(onnx) || !Files.isReadable(tokenizer)) {
                unavailable = true;
                LOG.infof("No embedding model in %s – semantic search disabled, using full text search only",
                        dir.toAbsolutePath());
                return null;
            }
            try {
                long start = System.currentTimeMillis();
                model = new OnnxEmbeddingModel(onnx.toString(), tokenizer.toString(), PoolingMode.MEAN);
                LOG.infof("Embedding model loaded from %s in %d ms", dir, System.currentTimeMillis() - start);
            } catch (RuntimeException | LinkageError e) {
                unavailable = true;
                LOG.warn("Could not load embedding model – semantic search disabled", e);
            }
            return model;
        }
    }

    private static String clean(String text) {
        if (text == null) {
            return "";
        }
        String s = text.replaceAll("\\s+", " ").trim();
        return s.length() > 2000 ? s.substring(0, 2000) : s;
    }
}
