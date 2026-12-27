<%@page import="com.ebay.cloud.reparo.workflow.util.JacksonUtil"%>
<%@page import="java.util.List" %>
<%@page import="java.util.Set" %>
<%@page import="java.util.TreeSet" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.diagnostics.FaultReport" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>

<style type="text/css">
.padding-0 {
  border: 0px solid transparent !important;
  padding: 0 0 0 0 !important;
}
.padding-0 div {
  margin-left: 0 !important;
}
</style>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity asset = result.getSingle();
    Entity diagnostics = asset.getSingleChild("networkConfig");
    
	if (diagnostics!=null) {  
	    List<Entity> attributes = diagnostics.getChildren("interfaces");
	    if (attributes.size() > 0) {
	%>
		<h3>Asset network configuration <%if(diagnostics.get("validation").contains("false"))
			{%>
			<font color="#990000"> is not valid!</font>
			<%} else{%>
			<font color="#006600"> is valid!</font>
			<%}%></h3>  	
		</br>
		 <div class="span11 box" style="margin:4px">
    		<div class="box-table">
   				<div class="content-inner">
					
				    	<%
				    		for (Entity attribute : attributes) {
				    		    Entity odb = attribute.getSingleChild("odb");
				    		    Entity netdb = attribute.getSingleChild("netdb");
				    		    String portStatusJson = FaultReport.getPortStatusJsonFromEntity(attribute.getSingleChild("portStatus"));
				    		    if(StringUtils.equalsIgnoreCase(portStatusJson, "{}")) {
				    		    	portStatusJson = "N/A";
				    		    }
				    		    int i = 0; %>
				    		    <div class="box-header" style="background:#EFEFEF">
				       			<i class="icon-list"></i> Type: <%= odb.get("intf")%>
				    		</div>
				    		<%if (odb == null || netdb == null) {
			    		    	%>
			    		    	<h>Failed performing validation.</h>
			    		    	<%
			    		    } else {%>
				    	 <table id="dTable" class="table table-bordered table-condensed">
				        <thead><tr><th>Attribute</th><th>CMS</th><th>Net Db</th><th>Fault</th></tr></thead>
				        <tbody>
				    			<tr>
				                    <td nowrap class="span3"><b>mac:</b></td>
				                    <td class="span5"><%= odb.get("mac")%></td>
				                    <td class="span5"><%=""%></td>
				                    <td class="span2"><%=""%></td></tr>
				                 <tr>
				                 	<td class="span3" style="max-width:400px;word-wrap:break-word;"><b>port:</b></td>
				                    <td style="max-width:400px;word-wrap:break-word">

				                    <div class="container-fluid padding-0">
									  <div class="row-fluid">
									    <div class="span2">
									      <span class="label">Name</span>
									    </div>
									    <div class="span10">
									      <%= odb.get("port")%>
									    </div>
									  </div>
									  <div class="row-fluid">
									    <div class="span2">
									      <span class="label" rel="tooltip" title="The real-time port status loaded via netforce">Status</span>
									      
									    </div>
									    <div class="span10">
									      <span class="port-detail-status-span"><%= portStatusJson%></span>
									    </div>
									  </div>
									</div>
													                    
			
				                    
				                    
				                    </td>
				                    <td style="max-width:400px;word-wrap:break-word"><%= netdb.get("port")%></td>
				                    <td style="max-width:400px;word-wrap:break-word">
				                    <%	if((odb.get("port").equals("N/A")) ||(netdb.get("port").equals("N/A")) || (!odb.get("port").equals(netdb.get("port")))){%>
		                    				<span style="display:none">faulty</span>
           									 <button class="btn btn-mini btn-danger disabled">
          							 		 <i class="icon-thumbs-down icon-white"></i></button>
			            	    	<%} else {%>
			            	    			<button class="btn btn-mini btn-success disabled">
          								  	<i class="icon-thumbs-up icon-white"></i></button>
			            	    	<%} %>
				            	    </td>
				                </tr>
				                <tr>
				                 	<td class="span3" style="max-width:400px;word-wrap:break-word"><b>vlan bound on interface:</b></td>
				                    <td style="max-width:400px;word-wrap:break-word"><%= odb.get("vlanOnInterface")%></td>
				                    <td style="max-width:400px;word-wrap:break-word"><%= netdb.get("vlan")%></td>
				                    <td style="max-width:400px;word-wrap:break-word">
				                    <%	if((odb.get("vlanOnInterface").equals("N/A")) ||(netdb.get("vlan").equals("N/A")) || (!odb.get("vlanOnInterface").equals(netdb.get("vlan")))){%>
		                    				<span style="display:none">faulty</span>
           									 <button class="btn btn-mini btn-danger disabled">
          							 		 <i class="icon-thumbs-down icon-white"></i></button>
			            	    	<%} else {%>
			            	    			<button class="btn btn-mini btn-success disabled">
          								  	<i class="icon-thumbs-up icon-white"></i></button>
			            	    	<%} %>
				            	    </td>
				                </tr>
				                <tr>
				                 	<td class="span3" style="max-width:400px;word-wrap:break-word"><b>vlan configured on port:</b></td>
				                    <td style="max-width:400px;word-wrap:break-word"><%= odb.get("vlanOnPort")%></td>
				                    <td style="max-width:400px;word-wrap:break-word"><%= netdb.get("vlan")%></td>
				                    <td style="max-width:400px;word-wrap:break-word">
				                    <%	if((odb.get("vlanOnPort").equals("N/A")) ||(netdb.get("vlan").equals("N/A")) || (!odb.get("vlanOnPort").equals(netdb.get("vlan")))){%>
		                    				<span style="display:none">faulty</span>
           									 <button class="btn btn-mini btn-danger disabled">
          							 		 <i class="icon-thumbs-down icon-white"></i></button>
			            	    	<%} else {%>
			            	    			<button class="btn btn-mini btn-success disabled">
          								  	<i class="icon-thumbs-up icon-white"></i></button>
			            	    	<%} %>
				            	    </td>
				                </tr>
				               </tbody>
				    </table>
				    	<%} 
				    	} %>           
				        
		</div></div></div>
	    <% } else {%>
	    	<div class="span11 alert alert-error" style="margin:4px"><font color="#990000">Validation details not found.</font></div>
	    <% } %>
	  <% } else { %>
    	<br style="clear:both"/>
        <div class="span11 alert alert-error" style="margin:4px"><font color="#990000">Validation Failure.</font></div>
  <% } %>
<% } %>
</div>
<script type="text/javascript">
$(".dTable").tablesorter({sortList: [[0,0]]});

$(document).ready(
		function() {
			$(".port-detail-status-span").each(function() {
				var val = $(this).text();
				$(this).html(syntaxJson(val));
			});
			$("[rel=tooltip]").tooltipster({contentAsHTML: true});
		});

function syntaxJson(data) {
	try {
		var json = data;
		if (typeof json != 'object') {
			json = JSON.parse(data);
		}
		if (typeof json == 'object') {
			json = JSON.stringify(json, undefined, 2);
			return "<pre>" + json + "</pre>";
		}
	} catch (e) {
	}
	return "<pre>"+data+"</pre>";
}

</script>
<div class="diagnosticModal"></div>
<%@include file="../apifooter.jsp"%>
