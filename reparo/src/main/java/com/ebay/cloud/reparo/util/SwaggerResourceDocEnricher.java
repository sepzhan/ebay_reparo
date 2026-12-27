package com.ebay.cloud.reparo.util;

import io.swagger.annotations.Api;
import io.swagger.models.Operation;
import io.swagger.models.Path;
import io.swagger.models.Swagger;
import io.swagger.models.parameters.Parameter;
import java.io.InputStream;
import java.lang.annotation.AnnotationFormatError;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.Validate;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Enriches Swagger output with descriptions extracted by Jersey ResourceDoc.
 *
 * ResourceDoc Javadoc blocks (like the ones in Assets.java) are compiled into
 * WEB-INF/classes/resourcedoc.xml (classpath resource: resourcedoc.xml).
 * swagger-jaxrs 1.5.x does not consume this file automatically.
 */
public final class SwaggerResourceDocEnricher {

    private SwaggerResourceDocEnricher() {
    }

    private static final class MethodDoc {
        final String comment;
        final Map<String, String> paramComments;
        final Set<String> paramSignatureKeys;

        MethodDoc(String comment, Map<String, String> paramComments, Set<String> paramSignatureKeys) {
            this.comment = comment;
            this.paramComments = paramComments;
            this.paramSignatureKeys = paramSignatureKeys;
        }
    }

    /**
     * The parsed contents of {@code resourcedoc.xml}: method docs indexed by swagger tag key, then by
     * Java method name, plus fallback descriptions for common parameters.
     *
     * <p>Thread safety: immutable after construction and published through {@link IndexHolder}'s
     * class initialization, so it is safely shared by concurrent swagger renders. Both maps are
     * wrapped unmodifiable; the nested maps and lists are never mutated after
     * {@link SwaggerResourceDocEnricher#loadIndex} returns, and {@code enrichOperation} only reads
     * them.
     */
    private static final class ResourceDocIndex {
        /** The index used when {@code resourcedoc.xml} is missing or cannot be parsed. */
        static final ResourceDocIndex EMPTY = new ResourceDocIndex(
                Collections.<String, Map<String, List<MethodDoc>>>emptyMap(),
                Collections.<String, String>emptyMap());

        private final Map<String, Map<String, List<MethodDoc>>> byTagThenMethod;
        private final Map<String, String> commonParamComments;

        /**
         * Creates an index over fully built maps.
         *
         * <p>The maps are wrapped unmodifiable rather than copied; the caller must not keep
         * mutating them after handing them over.
         *
         * @param byTagThenMethod tag key to method name to candidate docs; must not be {@code null}
         * @param commonParamComments common parameter name to description; must not be {@code null}
         * @throws IllegalArgumentException if either map is {@code null}
         */
        ResourceDocIndex(Map<String, Map<String, List<MethodDoc>>> byTagThenMethod,
                Map<String, String> commonParamComments) {
            Validate.notNull(byTagThenMethod, "byTagThenMethod must not be null");
            Validate.notNull(commonParamComments, "commonParamComments must not be null");
            this.byTagThenMethod = Collections.unmodifiableMap(byTagThenMethod);
            this.commonParamComments = Collections.unmodifiableMap(commonParamComments);
        }

        /**
         * Reports whether the index holds no method docs at all.
         *
         * <p>True for {@link #EMPTY}, i.e. when {@code resourcedoc.xml} was missing or could not be
         * parsed; callers use it to skip walking the swagger model when there is nothing to apply.
         *
         * @return {@code true} when no class registered any method docs
         */
        boolean isEmpty() {
            return byTagThenMethod.isEmpty();
        }

        /**
         * Fills in a single operation's missing summary, description and parameter descriptions
         * from the docs in this index.
         *
         * <p>Delegates to {@link SwaggerResourceDocEnricher#enrichOperation}, which picks the method
         * docs by the operation's first tag and operation id and never overwrites values swagger
         * already has. A {@code null} operation, or one with no matching docs, is left untouched.
         *
         * @param op the operation to enrich in place; may be {@code null}
         */
        void enrich(Operation op) {
            enrichOperation(op, byTagThenMethod, commonParamComments);
        }
    }

    /**
     * Lazily builds the {@link ResourceDocIndex} once, on the first swagger render, using the
     * initialization-on-demand holder idiom: the JVM's class-initialization lock makes the one-time
     * build thread safe without a lock on the render path.
     *
     * <p>{@link SwaggerResourceDocEnricher#loadIndex} catches every {@code Throwable}, so a failed
     * load caches the empty index rather than leaving this class in an erroneous state (which would
     * turn every later read of {@code INDEX} into a {@code NoClassDefFoundError}).
     */
    private static final class IndexHolder {
        static final ResourceDocIndex INDEX = loadIndex();
    }

    /**
     * Fills in missing summaries, descriptions and parameter descriptions on every operation of a
     * generated swagger model, using the Javadoc that Jersey ResourceDoc compiled into
     * {@code resourcedoc.xml}.
     *
     * <p>The doc index is built from {@code resourcedoc.xml} once, on first use, and reused for every
     * later render (see {@link IndexHolder}); the file is packaged in the WAR and cannot change while
     * the application runs. Values swagger already has (e.g. from {@code @ApiOperation}) are never
     * overwritten.
     *
     * <p>Enrichment is best-effort: a {@code null}/empty model is left untouched, and any exception
     * while enriching is swallowed so that swagger generation never fails because of docs. Reading
     * the index happens inside the same guard, and a {@code LinkageError} (e.g. a
     * {@code NoClassDefFoundError} from a failed {@link IndexHolder} initialization) is swallowed
     * too, as a second line of defense behind {@link #loadIndex}'s own catch-all.
     *
     * @param swagger the generated swagger model to enrich in place; may be {@code null}
     */
    public static void enrichFromResourceDocXml(Swagger swagger) {
        if (Objects.isNull(swagger) || Objects.isNull(swagger.getPaths()) || swagger.getPaths().isEmpty()) {
            return;
        }
        try {
            ResourceDocIndex index = IndexHolder.INDEX;
            if (index.isEmpty()) {
                return;
            }
            for (Object keyObj : swagger.getPaths().keySet()) {
                String pathKey = String.valueOf(keyObj);
                Path path = swagger.getPath(pathKey);
                if (Objects.isNull(path)) {
                    continue;
                }
                index.enrich(path.getGet());
                index.enrich(path.getPost());
                index.enrich(path.getPut());
                index.enrich(path.getDelete());
                index.enrich(path.getPatch());
                index.enrich(path.getOptions());
                index.enrich(path.getHead());
            }
        } catch (Exception | LinkageError e) {
            // Best-effort only; swagger generation must not fail due to docs.
        }
    }

    /**
     * Parses {@code resourcedoc.xml} from the classpath into a {@link ResourceDocIndex}.
     *
     * <p>Each {@code classDoc}'s method docs are registered under every tag key of that class (see
     * {@link #tagKeysFor}), and the first documented description of each common parameter
     * ({@code output}, {@code callback}) is kept as a fallback for methods that don't document it.
     *
     * <p>Called once, from {@link IndexHolder}'s static initializer, so it must never throw: a
     * missing resource or any failure while building the index, including an {@code Error} such as
     * {@code FactoryConfigurationError} from a bad JAXP factory, yields an empty index. That makes
     * {@link #enrichFromResourceDocXml} a no-op instead of failing class initialization (which would
     * turn every later render into a {@code NoClassDefFoundError}). The empty result is cached for
     * the life of the application, which is acceptable because the docs are cosmetic.
     *
     * @return the parsed index; empty when {@code resourcedoc.xml} is absent or unreadable, never
     *         {@code null}
     */
    private static ResourceDocIndex loadIndex() {
        // Map of swagger tag (lowercased) -> methodName -> list of MethodDoc candidates.
        // We use the tag to pick the correct class (e.g. Assets -> tag "assets").
        Map<String, Map<String, List<MethodDoc>>> byTagThenMethod = new HashMap<String, Map<String, List<MethodDoc>>>();

        // Fallback descriptions for common parameters that may not be explicitly documented on every method.
        // We intentionally keep this scoped to commonly repeated params to reduce risk of incorrect attribution.
        Map<String, String> commonParamComments = new HashMap<String, String>();

        InputStream in = null;
        try {
            ClassLoader cl = SwaggerResourceDocEnricher.class.getClassLoader();
            in = Objects.nonNull(cl) ? cl.getResourceAsStream("resourcedoc.xml") : null;
            if (Objects.isNull(in)) {
                return ResourceDocIndex.EMPTY;
            }

            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(false);
            dbf.setExpandEntityReferences(false);
            Document doc = dbf.newDocumentBuilder().parse(in);

            NodeList classDocs = doc.getElementsByTagName("classDoc");
            for (int c = 0; c < classDocs.getLength(); c++) {
                Node classNode = classDocs.item(c);
                if (!(classNode instanceof Element)) {
                    continue;
                }
                Element classDocEl = (Element) classNode;

                String className = textOfFirstChild(classDocEl, "className");
                if (StringUtils.isBlank(className)) {
                    continue;
                }
                Set<String> tagKeys = tagKeysFor(className);
                if (tagKeys.isEmpty()) {
                    continue;
                }

                Map<String, List<MethodDoc>> byMethod = new HashMap<String, List<MethodDoc>>();

                Element methodDocsEl = firstChildElement(classDocEl, "methodDocs");
                if (Objects.isNull(methodDocsEl)) {
                    continue;
                }
                NodeList methodDocNodes = methodDocsEl.getElementsByTagName("methodDoc");
                for (int i = 0; i < methodDocNodes.getLength(); i++) {
                    Node node = methodDocNodes.item(i);
                    if (!(node instanceof Element)) {
                        continue;
                    }
                    Element methodDocEl = (Element) node;

                    String methodName = textOfFirstChild(methodDocEl, "methodName");
                    if (StringUtils.isBlank(methodName)) {
                        continue;
                    }

                    String comment = textOfFirstChild(methodDocEl, "commentText");

                    Map<String, String> paramComments = new HashMap<String, String>();
                    Set<String> paramSig = new HashSet<String>();

                    Element paramDocsEl = firstChildElement(methodDocEl, "paramDocs");
                    if (Objects.nonNull(paramDocsEl)) {
                        NodeList paramDocNodes = paramDocsEl.getElementsByTagName("paramDoc");
                        for (int j = 0; j < paramDocNodes.getLength(); j++) {
                            Node pNode = paramDocNodes.item(j);
                            if (!(pNode instanceof Element)) {
                                continue;
                            }
                            Element paramDocEl = (Element) pNode;
                            String paramName = textOfFirstChild(paramDocEl, "paramName");
                            if (StringUtils.isBlank(paramName)) {
                                continue;
                            }

                            String paramComment = textOfFirstChild(paramDocEl, "commentText");
                            if (!StringUtils.isBlank(paramComment)) {
                                // Always map by Java parameter name.
                                paramComments.put(paramName, paramComment);

                                if (isCommonParam(paramName) && !commonParamComments.containsKey(paramName)) {
                                    commonParamComments.put(paramName, paramComment);
                                }

                                // Also map by JAX-RS annotation value when present.
                                Map<String, String> jaxrsNames = extractJaxrsParamNames(paramDocEl);
                                if (Objects.nonNull(jaxrsNames) && !jaxrsNames.isEmpty()) {
                                    for (String annType : jaxrsNames.keySet()) {
                                        String v = jaxrsNames.get(annType);
                                        if (!StringUtils.isBlank(v)) {
                                            paramComments.put(v, paramComment);

                                            if (isCommonParam(v) && !commonParamComments.containsKey(v)) {
                                                commonParamComments.put(v, paramComment);
                                            }
                                        }
                                    }
                                }
                            }

                            // Signature keys for disambiguation between overloaded methods.
                            Map<String, String> jaxrsNamesForSig = extractJaxrsParamNames(paramDocEl);
                            if (Objects.nonNull(jaxrsNamesForSig) && !jaxrsNamesForSig.isEmpty()) {
                                for (String annType : jaxrsNamesForSig.keySet()) {
                                    String v = jaxrsNamesForSig.get(annType);
                                    String inKey = swaggerInForJaxrsAnnotation(annType);
                                    if (!StringUtils.isBlank(inKey) && !StringUtils.isBlank(v)) {
                                        paramSig.add(inKey + ":" + v);
                                    }
                                }
                            }
                        }
                    }

                    MethodDoc methodDoc = new MethodDoc(comment, paramComments, paramSig);
                    List<MethodDoc> list = byMethod.get(methodName);
                    if (Objects.isNull(list)) {
                        list = new ArrayList<MethodDoc>();
                        byMethod.put(methodName, list);
                    }
                    list.add(methodDoc);
                }
                registerUnderTagKeys(byTagThenMethod, tagKeys, byMethod);
            }
            return new ResourceDocIndex(byTagThenMethod, commonParamComments);
        } catch (Throwable t) {
            // Best-effort only; swagger generation must not fail due to docs. Throwable, not
            // Exception: this runs in a static initializer, and an escaping Error would leave
            // IndexHolder permanently erroneous instead of caching the empty index.
            return ResourceDocIndex.EMPTY;
        } finally {
            try {
                if (Objects.nonNull(in)) {
                    in.close();
                }
            } catch (Exception ignore) {
                // ignore
            }
        }
    }

    private static void enrichOperation(Operation op, Map<String, Map<String, List<MethodDoc>>> byTagThenMethod,
            Map<String, String> commonParamComments) {
        if (op == null) {
            return;
        }

        String operationId = op.getOperationId();
        if (StringUtils.isBlank(operationId)) {
            return;
        }

        String tagKey = firstTagKey(op);
        Map<String, List<MethodDoc>> byMethod = tagKey != null ? byTagThenMethod.get(tagKey) : null;
        if (byMethod == null || byMethod.isEmpty()) {
            return;
        }

        String baseOperationId = stripNumericSuffix(operationId);
        List<MethodDoc> candidates = byMethod.get(baseOperationId);
        if ((candidates == null || candidates.isEmpty()) && !baseOperationId.equals(operationId)) {
            candidates = byMethod.get(operationId);
        }
        if (candidates == null || candidates.isEmpty()) {
            return;
        }

        MethodDoc doc = pickBestCandidate(candidates, op);
        if (doc == null) {
            return;
        }

        if (!StringUtils.isBlank(doc.comment)) {
            // Swagger UI uses summary in operation list, and description in operation detail.
            if (StringUtils.isBlank(op.getSummary())) {
                op.setSummary(firstLine(doc.comment));
            }
            if (StringUtils.isBlank(op.getDescription())) {
                op.setDescription(doc.comment);
            }
        }

        if (op.getParameters() != null) {
            for (Parameter p : op.getParameters()) {
                if (p == null) {
                    continue;
                }
                if (!StringUtils.isBlank(p.getDescription())) {
                    continue;
                }
                String paramName = p.getName();
                if (StringUtils.isBlank(paramName)) {
                    continue;
                }
                String pc = doc.paramComments != null ? doc.paramComments.get(paramName) : null;
                if (StringUtils.isBlank(pc) && commonParamComments != null && isCommonParam(paramName)) {
                    pc = commonParamComments.get(paramName);
                }
                if (!StringUtils.isBlank(pc)) {
                    p.setDescription(pc);
                }
            }
        }
    }

    private static boolean isCommonParam(String name) {
        if (StringUtils.isBlank(name)) {
            return false;
        }
        String n = name.trim();
        return "output".equalsIgnoreCase(n) || "callback".equalsIgnoreCase(n);
    }

    private static MethodDoc pickBestCandidate(List<MethodDoc> candidates, Operation op) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        if (candidates.size() == 1) {
            return candidates.get(0);
        }

        Set<String> swaggerSig = operationParamSignature(op);
        int bestScore = -1;
        int bestExtra = Integer.MAX_VALUE;
        MethodDoc best = null;
        boolean tie = false;

        for (MethodDoc c : candidates) {
            Set<String> candSig = c != null && c.paramSignatureKeys != null ? c.paramSignatureKeys : Collections.<String>emptySet();
            int score = intersectionSize(swaggerSig, candSig);
            int extra = differenceSize(candSig, swaggerSig);

            if (score > bestScore || (score == bestScore && extra < bestExtra)) {
                bestScore = score;
                bestExtra = extra;
                best = c;
                tie = false;
            } else if (score == bestScore && extra == bestExtra) {
                tie = true;
            }
        }

        // If we can't choose uniquely, skip to avoid wrong attribution.
        if (tie) {
            return null;
        }
        return best;
    }

    private static Set<String> operationParamSignature(Operation op) {
        Set<String> out = new HashSet<String>();
        if (op == null || op.getParameters() == null) {
            return out;
        }
        for (Parameter p : op.getParameters()) {
            if (p == null) {
                continue;
            }
            String in = p.getIn();
            String name = p.getName();
            if (StringUtils.isBlank(in) || StringUtils.isBlank(name)) {
                continue;
            }
            out.add(in + ":" + name);
        }
        return out;
    }

    private static int intersectionSize(Set<String> a, Set<String> b) {
        if (a == null || a.isEmpty() || b == null || b.isEmpty()) {
            return 0;
        }
        int n = 0;
        for (String k : a) {
            if (b.contains(k)) {
                n++;
            }
        }
        return n;
    }

    private static int differenceSize(Set<String> a, Set<String> b) {
        if (a == null || a.isEmpty()) {
            return 0;
        }
        if (b == null || b.isEmpty()) {
            return a.size();
        }
        int n = 0;
        for (String k : a) {
            if (!b.contains(k)) {
                n++;
            }
        }
        return n;
    }

    private static String stripNumericSuffix(String operationId) {
        if (StringUtils.isBlank(operationId)) {
            return operationId;
        }
        // swagger-jaxrs may generate operationIds like "assets_1" for uniqueness.
        int idx = operationId.lastIndexOf('_');
        if (idx <= 0 || idx >= operationId.length() - 1) {
            return operationId;
        }
        String suffix = operationId.substring(idx + 1);
        for (int i = 0; i < suffix.length(); i++) {
            char ch = suffix.charAt(i);
            if (ch < '0' || ch > '9') {
                return operationId;
            }
        }
        return operationId.substring(0, idx);
    }

    /**
     * Returns the index key for an operation's first swagger tag, which is how
     * {@link #enrichOperation} picks the resource class whose method docs apply to the operation.
     *
     * <p>Only the first tag is used; swagger-jaxrs puts the class's {@code @Api} tag first.
     *
     * @param op the operation; may be {@code null}
     * @return the normalized key (see {@link #normalizeTagKey}), or {@code null} when the operation
     *         is {@code null}, has no tags, or its first tag is blank
     */
    private static String firstTagKey(Operation op) {
        if (Objects.isNull(op) || Objects.isNull(op.getTags()) || op.getTags().isEmpty()) {
            return null;
        }
        return normalizeTagKey(op.getTags().get(0));
    }

    /**
     * Normalizes a swagger tag or class simple name into the key used by the tag index.
     *
     * <p>Every key written into, and looked up from, the index must go through this one method, so
     * registration ({@link #tagKeysFor}, {@link #toTagKey}) and lookup ({@link #firstTagKey}) can't
     * drift apart. Lowercasing uses {@link Locale#ROOT} so the key doesn't depend on the JVM's
     * default locale (e.g. Turkish dotless i).
     *
     * @param tag the raw tag or simple class name; may be {@code null} or blank
     * @return the trimmed, lowercased key, or {@code null} when {@code tag} is blank
     */
    private static String normalizeTagKey(String tag) {
        if (StringUtils.isBlank(tag)) {
            return null;
        }
        return tag.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns every swagger tag key (lowercased) under which a resource class's method docs must be
     * registered so that {@link #enrichOperation} can find them from an operation's first tag.
     *
     * <p>The class's simple name is always included, which covers resource classes whose {@code @Api}
     * tag equals their class name (e.g. {@code Assets}). The tags declared on the class's
     * {@code @Api} annotation are added too, so a class whose tag differs from its name (e.g.
     * {@code ResourceUtilizationController}, tagged {@code Utilization}) is still matched.
     *
     * <p>Loading the class is best-effort and does not run its static initializers: if it cannot be
     * loaded, its annotations cannot be parsed, or it has no {@code @Api} annotation, only the
     * simple-name key is returned, which is the behavior before tag lookup was added.
     *
     * @param fqcn fully qualified class name from resourcedoc.xml; may be blank
     * @return the tag keys for the class; empty when {@code fqcn} is blank, never {@code null}
     */
    private static Set<String> tagKeysFor(String fqcn) {
        Set<String> keys = new HashSet<String>();
        String simpleNameKey = toTagKey(fqcn);
        if (StringUtils.isBlank(simpleNameKey)) {
            return keys;
        }
        keys.add(simpleNameKey);
        try {
            boolean isStaticInitRequested = false;
            Class<?> resourceClass = Class.forName(fqcn.trim(), isStaticInitRequested,
                    SwaggerResourceDocEnricher.class.getClassLoader());
            Api api = resourceClass.getAnnotation(Api.class);
            if (Objects.nonNull(api) && Objects.nonNull(api.tags())) {
                for (String tag : api.tags()) {
                    String tagKey = normalizeTagKey(tag);
                    if (Objects.nonNull(tagKey)) {
                        keys.add(tagKey);
                    }
                }
            }
        } catch (ClassNotFoundException | LinkageError | AnnotationFormatError | RuntimeException e) {
            // Best-effort: fall back to the simple-name key alone. RuntimeException covers
            // TypeNotPresentException/EnumConstantNotPresentException from annotation parsing;
            // AnnotationFormatError is an Error but not a LinkageError. Either way only this
            // class loses its @Api tag keys, not the whole enrichment pass.
        }
        return keys;
    }

    /**
     * Registers one resource class's method docs under each of its tag keys.
     *
     * <p>When another class has already registered docs under the same key (two classes sharing a
     * tag), the method-doc candidate lists are merged rather than replaced, so
     * {@link #pickBestCandidate} can still choose between them by parameter signature, or skip the
     * operation when it cannot choose uniquely.
     *
     * @param byTagThenMethod the tag key to method name to candidates index being built; updated in place
     * @param tagKeys the class's tag keys, from {@link #tagKeysFor}
     * @param byMethod the class's method name to candidates map
     * @throws IllegalArgumentException if any argument is {@code null}
     */
    private static void registerUnderTagKeys(Map<String, Map<String, List<MethodDoc>>> byTagThenMethod,
            Set<String> tagKeys, Map<String, List<MethodDoc>> byMethod) {
        Validate.notNull(byTagThenMethod, "byTagThenMethod must not be null");
        Validate.notNull(tagKeys, "tagKeys must not be null");
        Validate.notNull(byMethod, "byMethod must not be null");
        for (String tagKey : tagKeys) {
            Map<String, List<MethodDoc>> existing = byTagThenMethod.get(tagKey);
            if (Objects.isNull(existing)) {
                existing = new HashMap<String, List<MethodDoc>>();
                byTagThenMethod.put(tagKey, existing);
            }
            for (Map.Entry<String, List<MethodDoc>> entry : byMethod.entrySet()) {
                List<MethodDoc> candidates = existing.get(entry.getKey());
                if (Objects.isNull(candidates)) {
                    candidates = new ArrayList<MethodDoc>();
                    existing.put(entry.getKey(), candidates);
                }
                candidates.addAll(entry.getValue());
            }
        }
    }

    /**
     * Returns the index key derived from a class's simple name, e.g. {@code assets} for
     * {@code com.ebay.cloud.reparo.api.Assets}.
     *
     * <p>This matches resource classes whose {@code @Api} tag equals their class name; classes
     * tagged differently are matched through {@link #tagKeysFor} instead.
     *
     * @param fqcn fully qualified (or simple) class name; may be {@code null} or blank
     * @return the normalized key (see {@link #normalizeTagKey}), or {@code null} when
     *         {@code fqcn} or its simple-name part is blank
     */
    private static String toTagKey(String fqcn) {
        if (StringUtils.isBlank(fqcn)) {
            return null;
        }
        int idx = fqcn.lastIndexOf('.');
        String simple = idx >= 0 ? fqcn.substring(idx + 1) : fqcn;
        return normalizeTagKey(simple);
    }

    private static String swaggerInForJaxrsAnnotation(String annotationTypeName) {
        if (StringUtils.isBlank(annotationTypeName)) {
            return null;
        }
        if ("javax.ws.rs.PathParam".equals(annotationTypeName)) {
            return "path";
        }
        if ("javax.ws.rs.QueryParam".equals(annotationTypeName)) {
            return "query";
        }
        if ("javax.ws.rs.HeaderParam".equals(annotationTypeName)) {
            return "header";
        }
        if ("javax.ws.rs.FormParam".equals(annotationTypeName)) {
            return "formData";
        }
        return null;
    }

    private static Map<String, String> extractJaxrsParamNames(Element paramDocEl) {
        if (paramDocEl == null) {
            return null;
        }

        // Return a small map of {annotationTypeName -> paramValue}
        // where paramValue is the @XxxParam("value") name.
        Map<String, String> out = new HashMap<String, String>();

        Element annotationDocsEl = firstChildElement(paramDocEl, "annotationDocs");
        if (annotationDocsEl == null) {
            return out;
        }

        NodeList annotationDocNodes = annotationDocsEl.getElementsByTagName("annotationDoc");
        for (int i = 0; i < annotationDocNodes.getLength(); i++) {
            Node n = annotationDocNodes.item(i);
            if (!(n instanceof Element)) {
                continue;
            }
            Element annEl = (Element) n;
            String annType = textOfFirstChild(annEl, "annotationTypeName");
            if (StringUtils.isBlank(annType)) {
                continue;
            }

            // We care about these because Swagger parameter names are derived from them.
            if (!("javax.ws.rs.PathParam".equals(annType)
                    || "javax.ws.rs.QueryParam".equals(annType)
                    || "javax.ws.rs.FormParam".equals(annType)
                    || "javax.ws.rs.HeaderParam".equals(annType))) {
                continue;
            }

            Element attrsEl = firstChildElement(annEl, "attributes");
            if (attrsEl == null) {
                continue;
            }

            NodeList attributeNodes = attrsEl.getElementsByTagName("attribute");
            for (int j = 0; j < attributeNodes.getLength(); j++) {
                Node a = attributeNodes.item(j);
                if (!(a instanceof Element)) {
                    continue;
                }
                Element attrEl = (Element) a;
                String name = textOfFirstChild(attrEl, "name");
                String value = textOfFirstChild(attrEl, "value");
                if ("value".equals(name) && !StringUtils.isBlank(value)) {
                    out.put(annType, value);
                }
            }
        }

        return out;
    }

    private static String firstLine(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() == 0) {
            return t;
        }
        int idx = t.indexOf('\n');
        if (idx >= 0) {
            return t.substring(0, idx).trim();
        }
        return t;
    }

    private static Element firstChildElement(Element parent, String tag) {
        if (parent == null) {
            return null;
        }
        NodeList list = parent.getElementsByTagName(tag);
        if (list == null || list.getLength() == 0) {
            return null;
        }
        Node n = list.item(0);
        return (n instanceof Element) ? (Element) n : null;
    }

    private static String textOfFirstChild(Element parent, String tag) {
        Element el = firstChildElement(parent, tag);
        if (el == null) {
            return null;
        }
        String text = el.getTextContent();
        return text != null ? text.trim() : null;
    }
}
