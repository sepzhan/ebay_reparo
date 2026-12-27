/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.ebay.cloud.reparo.api;

import com.ebay.cloud.reparo.util.LOG;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;
import javax.xml.bind.Marshaller;

import com.sun.jersey.server.wadl.WadlApplicationContext;
import com.sun.jersey.server.wadl.ApplicationDescription;
import com.sun.jersey.spi.resource.Singleton;
import com.sun.research.ws.wadl.Application;
import com.sun.research.ws.wadl.Resources;
import com.sun.research.ws.wadl.Resource;
import com.sun.research.ws.wadl.Method;
import com.sun.research.ws.wadl.Request;
import com.sun.research.ws.wadl.Param;
import com.sun.research.ws.wadl.Doc;
import com.sun.research.ws.wadl.ParamStyle;
import javax.xml.namespace.QName;
import com.ebay.cloud.reparo.api.data.PaasStatus;

@Produces({"application/vnd.sun.wadl+xml", "application/xml"})
@Singleton
@Path("wadl")
public class WadlResource {
 
    private static final String XML_HEADERS = "com.sun.xml.bind.xmlHeaders";
    private static final String XML_IHEADERS = "com.sun.xml.internal.bind.xmlHeaders";
    private static final String XML_CONTENT = "<?xml version='1.0' encoding='UTF-8' standalone='yes'?>\n";
    private static final String XSL_CONTENT = "<?xml-stylesheet type='text/xsl' href='/wadl.xsl'?>";
 
    private WadlApplicationContext wadlContext;
    private byte[] wadlXmlRepresentation;
 
    public WadlResource(@Context WadlApplicationContext wadlContext) {
        this.wadlContext = wadlContext;
    }

    /**
     * Display REST API in human readable format
     * @param uriInfo Standard jersey context.
     * @return WADL XML Representation of REST API
     */
    @GET
    public synchronized Response getWadl(@Context UriInfo uriInfo) {
        if (wadlXmlRepresentation == null) {
            ApplicationDescription applicationDesc = null;
            Application application = null;
            try
            {
                applicationDesc = wadlContext.getApplication(uriInfo);
                application = applicationDesc.getApplication();
                // Inject common headers into every method's request once, centrally
                try {
                    appendCommonHeaders(application);
                } catch (Exception ignore) {
                    // best-effort; do not fail WADL generation if structure unexpected
                }
            } catch (Exception e) {
                LOG.ERROR(this, "Failure getting WADL application: " + e.getMessage());
                return Response.status(PaasStatus.ERROR).entity("Failure getting WADL application").build();
            }

            try {
                final Marshaller marshaller = wadlContext.getJAXBContext().createMarshaller();
                try {
                    marshaller.setProperty(XML_IHEADERS, XSL_CONTENT);
                } catch (javax.xml.bind.PropertyException pex) {
                    marshaller.setProperty(XML_HEADERS, XSL_CONTENT);
                }

                marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
                marshaller.setProperty(Marshaller.JAXB_FRAGMENT, Boolean.TRUE);
                final ByteArrayOutputStream os = new ByteArrayOutputStream();
                os.write(XML_CONTENT.getBytes());
                os.write(XSL_CONTENT.getBytes());
                marshaller.marshal(application, os);
                wadlXmlRepresentation = os.toByteArray();
                os.close();
                LOG.INFO(this, "WadlXmlRepresentation configured!");
            } catch (Exception e) {
                LOG.WARN(this, e, "Could not marshal wadl Application: " + e.getMessage());
                return javax.ws.rs.core.Response.ok(application).build();
            }
        }
        return Response.ok(new ByteArrayInputStream(wadlXmlRepresentation)).build();
    }

    private void appendCommonHeaders(Application app) {
        if (app == null) return;
        if (app.getResources() == null) return;
        for (Resources resources : app.getResources()) {
            if (resources.getResource() == null) continue;
            for (Resource res : resources.getResource()) {
                walkResource(res);
            }
        }
    }

    private void walkResource(Resource res) {
        if (res == null) return;
        if (res.getMethodOrResource() != null) {
            for (Object item : res.getMethodOrResource()) {
                if (item instanceof Method) {
                    Method m = (Method) item;
                    Request req = m.getRequest();
                    if (req == null) {
                        req = new Request();
                        m.setRequest(req);
                    }
                    addHeader(req, "X-Auth-Token", "Reparo auth token. Mutually exclusive with X-EBAY-TF-AUTHORIZATION." +
		                                                   " To get reparo token: curl -s -X POST https://os-identity.vip.ebayc3.com/v2.0/tokens -H \"Content-Type: application/json\" " +
		                                                   " --data '{\"auth\": { \"passwordCredentials\": {\"username\": \"<your LDAP service account>\", \"password\": \"password\"}}}'", "string", false);
                    addHeader(req, "X-EBAY-TF-AUTHORIZATION", "Trust Fabric token. Mutually exclusive with X-Auth-Token. " +
		                                                              " Contact slack channel #platformsecurity for integration.", "string", false);
                    addHeader(req, "Content-Type", "Request content type (typically application/json).", "string", false);
                } else if (item instanceof Resource) {
                    walkResource((Resource) item);
                }
            }
        }
    }

    /**
     * Add a header parameter with configurable XML Schema type and required flag.
     * @param request WADL request node
     * @param name header name
     * @param docText documentation text
     * @param xsdType XML Schema local type name (e.g. "string", "boolean", "int")
     * @param required whether the header is required
     */
    private void addHeader(Request request, String name, String docText, String xsdType, boolean required) {
        Param p = new Param();
        p.setName(name);
        p.setStyle(ParamStyle.HEADER);
        p.setRequired(required);
        // Default to xsd:string if blank or null
        String effectiveType = (xsdType == null || xsdType.trim().isEmpty()) ? "string" : xsdType.trim();
        p.setType(new QName("http://www.w3.org/2001/XMLSchema", effectiveType));
        Doc d = new Doc();
        d.setTitle(name);
        d.getContent().add(docText);
        p.getDoc().add(d);
        request.getParam().add(p);
    }
}
