<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.helpers.ServiceHealth" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="net.sf.json.JSONObject" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="firmwaremaintenance" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>

<span style="float:right">

<br />
<a href="/dashboard/maf/index.jsp">MAF</a>
</span>

<% if (result == null) { %>
    <b>No assets found.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String source = metaData.get("source");
    String target = metaData.get("target");
    String biosNcAssets = metaData.get("biosNcAssets");
    String bmcNcAssets = metaData.get("bmcNcAssets");
    String allNcAssets = metaData.get("allNcAssets");
    
    String ftype = null;
    boolean filter = false;
    if (!StringUtils.isBlank(it.getFilter())) {
        filter = true;
        ftype = it.getFilter();
    }
    %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    	<td style="text-align:center"><b>All</b><br/><div class="btn btn-info btn-small" onclick="filterContent('all','<%=metaData.get("source")%>','<%=metaData.get("target")%>');"><h4><%=metaData.get("all")%></h4></div></td>
    	<!--<td style="text-align:center"><b>All Compliant</b><br/><div class="btn btn-success btn-small" onclick="filterContent('allCompliant','<%=metaData.get("source")%>','<%=metaData.get("target")%>');"><h4><%=metaData.get("allCompliant")%></h4></div></td>
    	<td style="text-align:center"><b>All Non-compliant</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('allNonCompliant','<%=metaData.get("source")%>','<%=metaData.get("target")%>');"><h4><%=metaData.get("allNonCompliant")%></h4></div></td>
    	<td style="text-align:center"><b>Bios Compliant</b><br/><div class="btn btn-success btn-small" onclick="filterContent('biosCompliant','<%=metaData.get("source")%>','<%=metaData.get("target")%>');"><h4><%=metaData.get("biosCompliant")%></h4></div></td>
    	<td style="text-align:center"><b>Bios Non-compliant</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('biosNonCompliant','<%=metaData.get("source")%>','<%=metaData.get("target")%>');"><h4><%=metaData.get("biosNonCompliant")%></h4></div></td>
    	 -->
    	<td style="text-align:center"><b>Bmc Compliant</b><br/><div class="btn btn-success btn-small" onclick="filterContent('bmcCompliant','<%=metaData.get("source")%>','<%=metaData.get("target")%>');"><h4><%=metaData.get("bmcCompliant")%></h4></div></td>
        <td style="text-align:center"><b>Bmc Non-compliant</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('bmcNonCompliant','<%=metaData.get("source")%>','<%=metaData.get("target")%>');"><h4><%=metaData.get("bmcNonCompliant")%></h4></div></td>
    </tr></tbody></table>
    <br /> 
    <form method="POST" action="/reparo/maf/processfirmwarenrtarget"
		onsubmit="return validateForm()">
		
		<input id="mainttype" type="hidden" name="mainttype" value="Firmware">
		<input id="source" type="hidden" name="source" value="Asset">
		<input id="biosNcAssets" type="hidden" name="biosNcAssets" value="<%=biosNcAssets%>">
		<input id="bmcNcAssets" type="hidden" name="bmcNcAssets" value="<%=bmcNcAssets%>">
		<input id="allNcAssets" type="hidden" name="allNcAssets" value="<%=allNcAssets%>">
		
		<!--<input type="radio" id="biosnc" name="fwtarget" value="biosnc"> Bios Non-compliant <br /> -->
    	<input type="radio" id="bmcnc" name="fwtarget" value="bmcnc" checked> Bmc Non-compliant <br />
    	<!--<input type="radio" id="allnc" name="fwtarget" value="allnc"> All Non-compliant <br />  -->
    	<br/> 
	    <input class="btn btn-primary" style="position: relative; top: 10px; width: 180px" type="submit" value="Schedule">
	    <br /><br /><br />
	</form>
    
    
<% if (filter) { %>
	<h4>Filter: <%=ftype%></h4> <br/>
	<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Asset</th><th>Rack</th><th>Fqdn</th><th>RR</th> <!-- <th>Bios Wisb</th><th>Bios Wiri</th> --><th>Bmc Wisb</th><th>Bmc Wiri</th><th>Compliant</th>
    </tr></thead><tbody>
    <% for (Entity easset : result.getResult()) {  %>
		<tr>
		<td><%=easset.get("assetid")%></td>
		<td><%=easset.get("rackid")%></td>
		<td><%=easset.get("fqdn")%></td>
		<td><%=easset.get("rr")%></td>
		<!--<td><%=easset.get("bioswisb")%></td>-->
		<!--<td><%=easset.get("bioswiri")%></td>-->
		<td><%=easset.get("bmcwisb")%></td>
		<td><%=easset.get("bmcwiri")%></td>
		<td>
		<% if (StringUtils.equalsIgnoreCase(easset.get("compliant"), "true")) { %>
			<font color="green"> &#10004; </font>
		<% } else { %>
			<font color="red"> &#10008; </font>
		<% } %>
		</td>
		</tr>
	<% } %>
	</tbody></table>
<% } %>
<% } %>
</div>

<script type="text/javascript">

	function filterContent(filter, source, target){
		window.location.href = "/reparo/maf/filterfirmwarenrdata/"+filter+"/"+source+"/"+encodeURIComponent(target);	    		
	}
	
	function validateForm() {		
		return true;
	}

</script>
<%@include file="../../apifooter.jsp"%>
