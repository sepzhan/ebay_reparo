<%@page import="java.lang.StringBuilder" %>
<%@page import="com.ebay.cloud.reparo.api.data.PaasResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%
StringBuilder navpath = new StringBuilder();

PaasResponse navresp = (PaasResponse)pageContext.findAttribute("it");
if (navresp != null && navresp.getId() != null) {
    String id = navresp.getId();
    if (id != null) {
        if ("cmsGet".equals(navresp.getAction()) ||
            "cmsUpdate".equals(navresp.getAction())) {
            navpath.append("<b>CMS Editor</b>");
        } else if ("applicationServices".equals(navresp.getAction())) {
            navpath.append("<a href='/reparo/applicationServices'><h5 style='display:inline'>Applications</h5></a>");
        } else if ("applicationService".equals(navresp.getAction()) || 
            "applicationHealth".equals(navresp.getAction()) ||
            "migrateraptor".equals(navresp.getAction()) ||
            "migrateraptorview".equals(navresp.getAction()) ||
            "markinuseview".equals(navresp.getAction())) {
            navpath.append("<a href='/reparo/applicationServices'><h5 style='display:inline'>Applications</h5></a>");
            if (Validator.isAppService(id)) {
                navpath.append(" &rarr; ")
                    .append("<a href='/reparo/applicationServices/details/")
                    .append(ServletUtils.urlEncode(id))
                    .append("'><h5 style='display:inline'>")
                    .append(navresp.getLabel()).append("</h5></a>");
            }
        } else if ("serviceInstances".equals(navresp.getAction())) {
            navpath.append("<a href='/reparo/applicationServices'><h5 style='display:inline'>Applications</h5></a>");
            if (Validator.isAppService(id)) {
                navpath.append(" &rarr; ")
                    .append("<a href='/reparo/applicationServices/details/")
                    .append(ServletUtils.urlEncode(id))
                    .append("'><h5 style='display:inline'>")
                    .append(navresp.getLabel()).append("</h5></a>");
            }
        } else if ("serviceInstance".equals(navresp.getAction())) {
            navpath.append("<a href='/reparo/applicationServices'><h5 style='display:inline'>Applications</h5></a>");
            if (Validator.isServiceInstance(id)) {
                navpath.append(" &rarr; ")
                    .append("<a href='/reparo/serviceInstances/")
                    .append(ServletUtils.urlEncode(navresp.getParentId()))
                    .append("'><h5 style='display:inline'>")
                    .append(navresp.getParent()).append("</h5></a>")
                    .append(" &rarr; ")
                    .append("<a href='/reparo/serviceInstances/details/")
                    .append(ServletUtils.urlEncode(id))
                    .append("'><h5 style='display:inline'>")
                    .append(navresp.getLabel()).append("</h5></a>");
            }
        } else if ("v3servers".equals(navresp.getAction())) {
            navpath.append("<a href='/reparo/v3/")
                .append(ServletUtils.urlEncode(id))
                .append("'><h5 style='display:inline'>")
                .append(navresp.getLabel()).append("</h5></a>");
        } else if ("rack".equals(navresp.getAction())) {
            navpath.append("<a href='/reparo/racks'><h5 style='display:inline'>Racks</h5></a>");
            navpath.append(" &rarr; ")
                .append("<a href='/reparo/racks/")
                .append(ServletUtils.urlEncode(id))
                .append("'><h5 style='display:inline'>")
                .append(navresp.getLabel()).append("</h5></a>");
	    } else if (Validator.isRack(id)) {
            navpath.append("<a href='/reparo/racks'><h5 style='display:inline'>Racks</h5></a>");
            navpath.append(" &rarr; ")
                .append("<a href='/reparo/racks/")
                .append(ServletUtils.urlEncode(id))
                .append("'><h5 style='display:inline'>")
                .append(navresp.getLabel()).append("</h5></a>");
	    } else if (Validator.isAsset(id) && navresp.getParent() != null) {
	        navpath.append("<a href='/reparo/racks'><h5 style='display:inline'>Racks</h5></a>");
	        navpath.append(" &rarr; ")
	            .append("<a href='/reparo/racks/")
	            .append(ServletUtils.urlEncode(navresp.getParent()))
	            .append("'><h5 style='display:inline'>")
	            .append(navresp.getParent()).append("</h5></a>");
	        navpath.append(" &rarr; ")
	            .append("<a href='/reparo/assets/")
	            .append(ServletUtils.urlEncode(navresp.getParent())).append('/')
	            .append(ServletUtils.urlEncode(id))
	            .append("'><h5 style='display:inline'>")
	            .append(navresp.getLabel()).append("</h5></a>");
	    } else if (Validator.isIPAddress(id) && navresp.getParent() != null &&
	        navresp.getLabel() != null) {
	        navpath.append("<a href='/reparo/racks'><h5 style='display:inline'>Racks</h5></a>");
	        navpath.append(" &rarr; ")
	            .append("<a href='/reparo/racks/")
	            .append(ServletUtils.urlEncode(navresp.getParent()))
	            .append("'><h5 style='display:inline'>")
	            .append(navresp.getParent()).append("</h5></a>");
	        navpath.append(" &rarr; ")
	            .append("<a href='/reparo/assets/")
	            .append(ServletUtils.urlEncode(navresp.getParent())).append('/')
	            .append(ServletUtils.urlEncode(navresp.getLabel()))
	            .append("'><h5 style='display:inline'>")
	            .append(navresp.getLabel()).append("</h5></a>");
	        navpath.append(" &rarr; ")
	            .append("<a href='/reparo/servers/")
	            .append(navresp.getId()).append("?rackid=")
	            .append(ServletUtils.urlEncode(navresp.getParent())).append("&assetid=")
	            .append(ServletUtils.urlEncode(navresp.getLabel()))
	            .append("'><h5 style='display:inline'>")
	            .append(navresp.getId()).append("</h5></a>");
        }
    }
}
%>
<%=navpath.toString()%>
