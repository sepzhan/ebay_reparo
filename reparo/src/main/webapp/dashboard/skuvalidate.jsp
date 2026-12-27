<%@page import="java.util.List" %>
<%@page import="java.util.Set" %>
<%@page import="java.util.TreeSet" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity asset = result.getSingle();
    Entity diagnostics = asset.getSingleChild("multisku");
	boolean ignoreRaidValidation = StringUtils.equalsIgnoreCase(diagnostics.get("skuname"), "HA4G5-Dell-R730XD-CFG");
    
	if (diagnostics.hasSingleChild("attributes")) {  
	    List<Entity> attributes = diagnostics.getChildren("attributes");
	    if (attributes.size() > 0) {	    	
	%>
		<h3>MultiSKU Validation</h3>             
	    <% if (diagnostics.contains("details")) { %>
	    	<br style="clear:both"/>
	        <div class="span11 alert alert-error" style="margin:4px"><b>Validation Failure:</b> <%=diagnostics.get("details")%></div>
	        <br/>
	    <% } %>
	    <br style="clear:both"/>
	    <table class="table table-condensed"><tbody>
	    <% if (diagnostics.contains("hardwaremodel")) { %>
	    <tr valign=top><td>
	        <%pageContext.setAttribute("diagnostic", diagnostics.get("hardwaremodel"));%>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>Hardware Model</b></td>
	       	</tr>
		<% } %> 
		
		<% if (diagnostics.contains("validatepayload")) { %>
		<tr valign=top><td>
	        <%pageContext.setAttribute("diagnostic", diagnostics.get("validatepayload"));%>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>Payload</b></td>
	       	</tr>
		<% } %>
		
		<% if (diagnostics.contains("processor")) { %>
	    <tr valign=top><td>
	        <%pageContext.setAttribute("diagnostic", diagnostics.get("processor"));%>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>Processor</b></td>
	       	</tr>
		<% } %> 
		
		<% if (diagnostics.contains("interfacespeed")) { %>
	    <tr valign=top><td>
	        <%pageContext.setAttribute("diagnostic", diagnostics.get("interfacespeed"));%>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>Interface Speed</b></td>
	       	</tr>
		<% } %>
		
	    <% if (diagnostics.contains("bmc")) { %>
	    <tr valign=top><td>
	        <%pageContext.setAttribute("diagnostic", diagnostics.get("bmc"));%>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>BMC</b></td>
	       	</tr>
		<% } %> 
		
		<% if (diagnostics.contains("bios")) { %>
	    <tr valign=top><td>
	        <%pageContext.setAttribute("diagnostic", diagnostics.get("bios"));%>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>BIOS</b></td>
	       	</tr>
		<% } %>
		
		<% 
		boolean rr = true;
		try{
	        if(!ignoreRaidValidation && attributes!=null){
		        for (Entity attribute : attributes) {
		    		Entity odb = attribute.getSingleChild("odb");		
		    		Entity payload = attribute.getSingleChild("payload");
		    		if(odb!=null && odb.getKeys()!=null && odb.getKeys().contains("raidctrlraidlevels")){
		    			 for (String key : odb.getKeys()) {
		    				 if(StringUtils.equalsIgnoreCase(key,"logicaldiskCount") && StringUtils.isNotBlank(odb.get(key))){
								if(!payload.contains(key) || !StringUtils.equalsIgnoreCase(odb.get(key), payload.get(key))){
									rr = false;
								}		    					
		    				 }
		    			 }
		    		}		    		
		        }
	        }
        }catch(Exception ignore){}
		if (!rr) { %>
	    <tr valign=top><td>
	        <%
	        pageContext.setAttribute("diagnostic", "false");	        
	        %>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>Logical Disk Count</b></td>
	       	</tr>
		<% } %>  
		
		<% if (diagnostics.contains("raid")) { %>
	    <tr valign=top><td>
	        <%pageContext.setAttribute("diagnostic", diagnostics.get("raid"));%>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>RAID</b></td>
	       	</tr>
		<% } %> 
		
		<% if (diagnostics.contains("gpu")) { %>
	    <tr valign=top><td>
	        <%pageContext.setAttribute("diagnostic", diagnostics.get("gpu"));%>
	        <%@include file="helpers/diagnosticstatus.jsp"%>
	        </td>
	        <td nowrap><b>GPU</b></td>
	       	</tr>
		<% } %> 
		
		</tbody></table> 
		<div>Facts URL : <a href="<%=diagnostics.get("facts_url")%>"><%=diagnostics.get("facts_url")%></a></div>
		</br>
		 <div class="span11 box" style="margin:4px">
    		<div class="box-header" style="background:#EFEFEF">
       			<i class="icon-list"></i> SKU: <%=diagnostics.get("skuname")%>
    		</div>
    		<div class="box-table">
   				<div class="content-inner">
					<table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
				        <thead><tr><th>Attribute</th><th>CMS</th><th>Payload</th></tr></thead>
				        <tbody>
				    	<%
				    		for (Entity attribute : attributes) {
				    		    Entity odb = attribute.getSingleChild("odb");
				    		    Entity payload = attribute.getSingleChild("payload");
				    		    int i = 0;
				    		    for (String key : odb.getKeys()) {
				    	%>  
				    			<tr valign=top>
				                    <td nowrap><b><%=key%></b></td>
				                    <td style="max-width:400px;word-wrap:break-word"><%= odb.get(key)%></td>
				                    <td style="max-width:400px;word-wrap:break-word"><%= payload.contains(key) ? (StringUtils.isBlank(payload.get(key)) ? "Not Found in Payload" : payload.get(key)) : "Not Found in Payload"%></td>
				               </tr>
				               <% } %>
				    	<% } %>           
				        </tbody>
				    </table></div></div>
		</div>
	    <% } else {%>
	    	<div class="span11 alert alert-error" style="margin:4px"><b>MultiSKU Validation Details Not found</b></div>
	    <% } %>
	  <% } else { %>
    	<% if (diagnostics.contains("details")) { %>
    	<br style="clear:both"/>
        <div class="span11 alert alert-error" style="margin:4px"><b>Validation Failure:</b> <%=diagnostics.get("details")%></div>
        <br/>
    <% } %>
  <% } %>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter({sortList: [[0,0]]});
</script>
<div class="diagnosticModal"></div>
<%@include file="../apifooter.jsp"%>
