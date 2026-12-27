<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="createbreakfix" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Create breakfix ticket to fix assets with faulty LOMs
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        Entity metaData = result.getMetadata();
        String assets = metaData.get("assets");
        %>
        
        <span style="float:right">
        <br />
        <a href="/dashboard/maf/index.jsp">MAF</a> &nbsp;/&nbsp;
    	</span>
    	
        <div class="box-table"><div class="content-inner">
        
        <form method="POST" action="/reparo/maf/createbreakfix" onsubmit="return validateForm()">
        
        <input id="assets" type="hidden" name="assets" value="<%=assets%>">
        
        <table border=0 cellpadding=2 cellspacing=2>        
        <tr valign=top><td><b>Assets to be fixed &nbsp;&nbsp;</b></td>
			<td> <%=assets%> <br /></td>
		</tr>
        </table>
		<br /> 
        <input class="btn btn-primary" style="position: relative; top: 10px; width: 180px" type="submit" value="Create Ticket">
        
        </form>
        </div>
        
        <% if (result != null) {
			int status = it.getStatus().getStatusCode(); 
			String msg = it.getStatus().getMessage(); %>
			<br>
			<h4><%=msg%></h4>
			<br>
		<% } %>

    </div>
</div>

<%@include file="../../apifooter.jsp"%>