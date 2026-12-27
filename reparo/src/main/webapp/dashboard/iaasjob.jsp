<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.PaasStatus" %>
<%@page import="com.ebay.cloud.reparo.diagnostics.FaultReport" %>
<%@page import="com.ebay.cloud.reparo.iaas.IaasFaults" %>
<%@page import="com.ebay.cloud.reparo.iaas.FaultMap" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobUtil" %>
<%@page import="com.ebay.cloud.reparo.util.EntityUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="net.sf.json.JSONObject" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="job"/>
</jsp:include>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.json-2.3.min.js" type="text/javascript"></script>
<div class="resultdata">
<% 
JobsResponse it = (JobsResponse)pageContext.findAttribute("it");
PaasStatus status = (it == null ? null : (it.getStatus() == null) ? null : it.getStatus());
if (status != null) {
    String jobname = JobUtil.getJobName(it.getId());
    FaultMap fmap = IaasFaults.find(status.getMessageCode());
    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
    if (fmap != null) {
        fault = fmap.getFault();
    }
%>
    <h4>IAAS Job <%=jobname%></h4>
    <table class="table table-condensed"><tbody>
    <tr valign=top><td nowrap>Job ID</td>
        <td><a target=_blank href="<%=PaasContext.getProperty("iaas.uri") + "job/status/" + ServletUtils.urlEncode(it.getId())%>?respformat=xml"><%=it.getId()%></a></td></tr>
    <% if (status.getStatusCode() != PaasStatus.OK) { %>
        <tr valign=top><td nowrap>IAAS Fault</td>
            <td><%=fault.toString()%></td></tr>
    <% } %>
    <% if (fmap != null) { %>
        <tr valign=top><td nowrap>IAAS Description</td>
            <td><%=fmap.getDescription()%></td></tr>
    <% } %>
    <tr valign=top><td nowrap>Status Code</td>
        <td><%=status.getStatusCode()%></td></tr>
    <tr valign=top><td nowrap>Message</td>
        <td style="max-width:400px;word-wrap:break-word"><%=status.getMessage()%></td></tr>
    <% if (!StringUtils.isBlank(status.getErrorMessage())) { %>
        <tr valign=top><td nowrap>Error</td>
            <td style="max-width:400px;word-wrap:break-word"><%=status.getErrorMessage()%></td></tr>
    <% } %>
    <tr valign=top><td nowrap>IAAS Response</td>
        <td style="max-width:400px;word-wrap:break-word"><pre><%=EntityUtil.stringifyJSON(status.getExceptionStack())%></pre></td></tr>
    </tbody></table>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
