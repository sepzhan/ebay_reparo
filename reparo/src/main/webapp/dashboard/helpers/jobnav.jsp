<%@page import="java.lang.StringBuilder" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResult" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.v1.common.types.JobStatus" %>
<%@page import="net.sf.json.JSONObject" %>
<%
StringBuilder navpath = new StringBuilder();

JobsResponse jobresp = (JobsResponse)pageContext.findAttribute("it");
JobsResult jobres = (jobresp == null ? null : (jobresp.getResult() == null || jobresp.getResult().getResult() == null || jobresp.getResult().getTotalNum() == 0) ? null : jobresp.getResult());
if ((jobres != null) && (jobres.getResult() != null))  {
    String id = jobresp.getId();
    JobStatus jobstatus = jobres.getResult().get(0);
    JSONObject jobr = null;
    JSONObject jobi = null;
    try {
        if (!StringUtils.isBlank(jobstatus.getResult())) {
            jobr = JSONObject.fromObject(jobstatus.getResult());
        }
        if (jobr != null && jobr.containsKey(JobConstants.INPUT)) {
            jobi = (JSONObject)jobr.get(JobConstants.INPUT);
        }
    } catch (Exception je) {
        //ignore
    }

    if (jobi != null && jobi.containsKey(JobConstants.TYPE)) {
        String jid = jobi.getString(JobConstants.ID);
        String name = jobi.getString(JobConstants.NAME);
        String type = jobi.getString(JobConstants.TYPE);
        String parent = jobi.containsKey(JobConstants.PARENT) ? 
            jobi.getString(JobConstants.PARENT) : null;

        if (JobConstants.TYPE_APP.equals(type)) {
            navpath.append("<a href='/reparo/applicationServices/details/")
                .append(ServletUtils.urlEncode(jid))
                .append("'><h5 style='display:inline'>")
                .append(name).append("</h5></a>");
        } else if (JobConstants.TYPE_INSTANCE.equals(type)) {
            navpath.append("<a href='/reparo/serviceInstances/details/")
                .append(ServletUtils.urlEncode(jid))
                .append("'><h5 style='display:inline'>")
                .append(name).append("</h5></a>");
        } else if (JobConstants.KVM.equals(type)) {
            navpath.append("<a href='/reparo/go/")
                .append(ServletUtils.urlEncode(jid))
                .append("'><h5 style='display:inline'>")
                .append(jid).append("</h5></a>");
        } else if (JobConstants.TYPE_ASSET.equals(type)) {
	        navpath.append("<a href='/reparo/racks'><h5 style='display:inline'>Racks</h5></a>");
	        navpath.append(" &rarr; ")
	            .append("<a href='/reparo/assets/")
	            .append(ServletUtils.urlEncode(parent))
	            .append("'><h5 style='display:inline'>")
	            .append(parent).append("</h5></a>");
	        navpath.append(" &rarr; ")
	            .append("<a href='/reparo/assets/")
	            .append(ServletUtils.urlEncode(parent)).append('/')
	            .append(ServletUtils.urlEncode(jid))
	            .append("'><h5 style='display:inline'>")
	            .append(name).append("</h5></a>");
        } else if (JobConstants.TYPE_RACK.equals(type)) {
	        navpath.append("<a href='/reparo/racks'><h5 style='display:inline'>Racks</h5></a>");
	        navpath.append(" &rarr; ")
	            .append("<a href='/reparo/racks/")
	            .append(ServletUtils.urlEncode(jid))
	            .append("'><h5 style='display:inline'>")
	            .append(name).append("</h5></a>");
        }
    } else if (Validator.isRack(id)) {
        navpath.append("<a href='/reparo/racks'><h5 style='display:inline'>Racks</h5></a>");
        navpath.append(" &rarr; ")
            .append("<a href='/reparo/racks/")
            .append(ServletUtils.urlEncode(id))
            .append("'><h5 style='display:inline'>")
            .append(jobresp.getLabel()).append("</h5></a>");
    }
}
%>
<%=navpath.toString()%>
