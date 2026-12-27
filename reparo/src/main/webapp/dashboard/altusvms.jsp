<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="altusvms" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No down servers/vms found.</b>
<% } else {
    Entity metadata = result.getMetadata();
%>
	<span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid">
	    <tbody><tr>
		    <td style="text-align:center"><b>Total VMs</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
		    <td style="text-align:center"><b>Pingable</b><br/><div class="btn btn-small btn-success" onclick="$.uiTableFilter($('#sTable'), 'true', ['Ping Status']);"><h4><%=metadata.get("pingable")%></h4></div></td>
		    <td style="text-align:center"><b>Non-Pingable</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#sTable'), 'false', ['Ping Status']);"><h4><%=metadata.get("nonpingable")%></h4></div></td>
		    <td style="text-align:center"><b>Reclaimable</b><br/><div class="btn btn-small btn-warning" onclick="$.uiTableFilter($('#sTable'), 'true', ['Reclaim']);"><h4><%=metadata.get("reclaimable")%></h4></div></td>
		</tr></tbody>
    </table>
    
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed">
    	<thead>
    		<tr>
    			<th>Label</th>
    			<th style="display:none">Ping Status</th>
    			<th style="display:none">Reclaim</th>
    			<th>Days Down</th>
    		</tr>
    	</thead>
    	<% for (Entity altusvms : result.getResult()) { %>
	    	<tr>
	    		<td><%=altusvms.get(StateConstants.LABEL) %>
	    			<% if ("false".equals(altusvms.get(StateConstants.PINGSTATUS))) { %>
	    				&nbsp;&nbsp;<i class="icon-thumbs-down"></i>
	    			<% }%>
	    		</td>
	    		<td style="display:none"><%=altusvms.get(StateConstants.PINGSTATUS)%></td>
	    		<td style="display:none"><%=altusvms.get("reclaim")%></td>
	    		<td><%=altusvms.get(StateConstants.DAYS_DOWN)%></td>
	    	</tr>
    	<% } %>
    </table>
	<script type="text/javascript">
    	$("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
