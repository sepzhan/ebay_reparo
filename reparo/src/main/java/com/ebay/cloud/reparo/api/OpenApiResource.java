package com.ebay.cloud.reparo.api;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

import io.swagger.jaxrs.config.BeanConfig;
import io.swagger.models.Scheme;
import io.swagger.models.SecurityRequirement;
import io.swagger.models.Swagger;
import io.swagger.models.auth.ApiKeyAuthDefinition;
import io.swagger.models.auth.In;
import io.swagger.util.Json;
import io.swagger.util.Yaml;

import com.ebay.cloud.reparo.util.SwaggerResourceDocEnricher;

@Path("")
public class OpenApiResource {

    private static final Logger LOG = Logger.getLogger(OpenApiResource.class.getName());

    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static volatile BeanConfig BEAN_CONFIG;

    private static boolean isLocalhostRequest(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String host = request.getServerName();
        if (host == null) {
            return false;
        }
        host = host.trim();
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "::1".equals(host);
    }

    private static List<Scheme> schemesForRequest(HttpServletRequest request) {
        // Swagger UI chooses the first scheme as the default for "Try it out".
        // Locally (localhost), force http only to avoid https fetch failures.
        if (isLocalhostRequest(request)) {
            return Arrays.asList(Scheme.HTTP);
        }
        // QA/prod: prefer https but keep http available.
        return Arrays.asList(Scheme.HTTPS, Scheme.HTTP);
    }

    private static Swagger copySwagger(Swagger swagger) {
        if (swagger == null) {
            return null;
        }
        try {
            // Deep copy to avoid mutating the shared Swagger instance.
            byte[] bytes = Json.mapper().writeValueAsBytes(swagger);
            return Json.mapper().readValue(bytes, Swagger.class);
        } catch (Exception ignore) {
            return swagger;
        }
    }

    private static void applyAuthHeaderSecurity(Swagger swagger) {
        if (swagger == null) {
            return;
        }

        // Expose an "Authorize" button in Swagger UI that sets X-Auth-Token for all requests.
        // Using Swagger 2.0 apiKey security scheme.
        if (swagger.getSecurityDefinitions() == null || !swagger.getSecurityDefinitions().containsKey("X-Auth-Token")) {
            swagger.addSecurityDefinition("X-Auth-Token", new ApiKeyAuthDefinition("X-Auth-Token", In.HEADER));
        }

        boolean alreadyRequired = false;
        if (swagger.getSecurity() != null) {
            for (SecurityRequirement req : swagger.getSecurity()) {
                if (req != null && req.getRequirements() != null && req.getRequirements().containsKey("X-Auth-Token")) {
                    alreadyRequired = true;
                    break;
                }
            }
        }

        if (!alreadyRequired) {
            swagger.addSecurity(new SecurityRequirement().requirement("X-Auth-Token"));
        }
    }

    private static void ensureInitialized(HttpServletRequest request) {
        if (INITIALIZED.get()) {
            return;
        }
        synchronized (OpenApiResource.class) {
            if (INITIALIZED.get()) {
                return;
            }
            BeanConfig beanConfig = new BeanConfig();
            beanConfig.setTitle("reparo");
            beanConfig.setVersion("1.0");
            // Default for QA/prod. We apply a localhost-only override at render time.
            beanConfig.setSchemes(new String[] { "https", "http" });

            String contextPath = request != null ? request.getContextPath() : "";
            if (contextPath == null) {
                contextPath = "";
            }

            // REST Servlet mapping in web.xml is "/reparo/*"
            beanConfig.setBasePath(contextPath + "/reparo");
            beanConfig.setResourcePackage("com.ebay.cloud.reparo.api,com.ebay.cloud.reparo.api.v2");

            ClassLoader originalCl = Thread.currentThread().getContextClassLoader();
            ClassLoader webappCl = OpenApiResource.class.getClassLoader();
            try {
                // In Tomcat, swagger-jaxrs scanning can fail if it runs under the wrong classloader.
                // Force the webapp classloader during scan.
                if (webappCl != null) {
                    Thread.currentThread().setContextClassLoader(webappCl);
                }
                beanConfig.setScan(true);
                beanConfig.scanAndRead();
            } finally {
                Thread.currentThread().setContextClassLoader(originalCl);
            }

            Swagger scanned = beanConfig.getSwagger();
            int pathCount = 0;
            if (scanned != null && scanned.getPaths() != null) {
                pathCount = scanned.getPaths().size();
            }
            LOG.info("Swagger scan completed. basePath=" + beanConfig.getBasePath() + ", resourcePackage="
                    + beanConfig.getResourcePackage() + ", paths=" + pathCount);

            BEAN_CONFIG = beanConfig;
            INITIALIZED.set(true);
        }
    }

    private Response renderJson(HttpServletRequest request) {
        ensureInitialized(request);
        Swagger swagger = BEAN_CONFIG != null ? BEAN_CONFIG.getSwagger() : null;
        if (swagger == null) {
            swagger = new Swagger();
        }

        Swagger swaggerOut = copySwagger(swagger);
        if (swaggerOut == null) {
            swaggerOut = new Swagger();
        }
        swaggerOut.setSchemes(schemesForRequest(request));
        applyAuthHeaderSecurity(swaggerOut);
        SwaggerResourceDocEnricher.enrichFromResourceDocXml(swaggerOut);

        try {
            String body = Json.mapper().writeValueAsString(swaggerOut);
            return Response.ok(body, MediaType.APPLICATION_JSON).build();
        } catch (Exception e) {
            return Response.serverError().entity("Failed to render OpenAPI JSON: " + e.getMessage()).build();
        }
    }

    private Response renderYaml(HttpServletRequest request) {
        ensureInitialized(request);
        Swagger swagger = BEAN_CONFIG != null ? BEAN_CONFIG.getSwagger() : null;
        if (swagger == null) {
            swagger = new Swagger();
        }

        Swagger swaggerOut = copySwagger(swagger);
        if (swaggerOut == null) {
            swaggerOut = new Swagger();
        }
        swaggerOut.setSchemes(schemesForRequest(request));
        applyAuthHeaderSecurity(swaggerOut);
        SwaggerResourceDocEnricher.enrichFromResourceDocXml(swaggerOut);

        try {
            String body = Yaml.mapper().writeValueAsString(swaggerOut);
            return Response.ok(body, "application/yaml").build();
        } catch (Exception e) {
            return Response.serverError().entity("Failed to render OpenAPI YAML: " + e.getMessage()).build();
        }
    }

    /**
     * When the Jersey servlet is mapped to an exact URL (e.g. /swagger.json), the pathInfo is empty.
     * Expose a root resource method so /swagger.json and /swagger.yaml work in that case.
     */
    @GET
    @Produces({ MediaType.APPLICATION_JSON, "application/yaml" })
    public Response openApiAtRoot(@Context HttpServletRequest request) {
        String servletPath = request != null ? request.getServletPath() : null;
        if (servletPath != null) {
            if (servletPath.endsWith("/swagger.yaml") || servletPath.endsWith("swagger.yaml")) {
                return renderYaml(request);
            }
            if (servletPath.endsWith("/swagger.json") || servletPath.endsWith("swagger.json")) {
                return renderJson(request);
            }
        }
        return Response.status(404).entity("Not Found").build();
    }

    @GET
    @Path("swagger.json")
    @Produces(MediaType.APPLICATION_JSON)
    public Response openApiJson(@Context HttpServletRequest request) {
        return renderJson(request);
    }

    @GET
    @Path("swagger.yaml")
    @Produces("application/yaml")
    public Response openApiYaml(@Context HttpServletRequest request) {
        return renderYaml(request);
    }
}
