<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="canceljob" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Cancel MAF Job
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        Entity metaData = result.getMetadata();
        String jobid = metaData.get("jobid");
        String user = null;
        if (!StringUtils.isBlank(it.getFilter())) {
            user = it.getFilter();
        }
        %>
        
        <span style="float:right">
        <br />
        <a href="/dashboard/maf/index.jsp">MAF</a> &nbsp;/&nbsp;
        <% if (!StringUtils.isBlank(user)){ %>
        	<a href="/reparo/maf/jobs?days=<%=PaasContext.getProperty("maf.jobs.history.days")%>&user=<%=user%>">My Jobs</a>
        <% } else { %>
        	<a href="/reparo/maf/jobs?days=<%=PaasContext.getProperty("maf.jobs.history.days")%>">All Jobs</a>
        <% } %>
    	</span>
    	
        <div class="box-table"><div class="content-inner">
        
        <form>
        <input id="jobid" type="hidden" name="jobid" value="<%=jobid%>">
        
        <table border=0 cellpadding=2 cellspacing=2>        
        <tr valign=top><td><b>MAF Jobid &nbsp;&nbsp;</b></td>
			<td> <%=jobid%> <br /><br /></td>
		</tr>
        </table>
        
        
        If only the maintenance start time needs to be updated, please use <a href="/reparo/maf/triggerreschedulejob/<%=jobid%>">RESCHEDULE</a>.      
        <br /> <br />
        If you do not plan to reschedule, please use <a onclick="return confirm('Are you sure you want to cancel the maintenance?');" href="/reparo/maf/canceljob/<%=jobid%>"><font color="red">CANCEL</font></a>. Canceling the job will also recom Hadoop nodes and markup Nudata nodes if any.

        </form>
        </div></div>

    </div>
</div>

<%@include file="../../apifooter.jsp"%>