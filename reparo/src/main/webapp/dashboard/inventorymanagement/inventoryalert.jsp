<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="inventoryalert" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Provide Inventory Threshold For Alerting
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> <br/>
		    <a href="/reparo/inventorymanagement/wirireport">View Wiri/Threshold Data</a> </br>
		</span>
        
        <%Entity part = result.getMetadata();
	        String pnumber = "";
	        String pregion = "";
	        String pmanufacturer = "";
	        String pdescription = "";
	        String pwiri = "0";
	        String pwisb = "";
	        String pthreshold = "";
	        String pstatus = "";
	        String preason = "";
	        if (part != null) {
	        		pnumber = part.get("partNumber");
	        		pregion = part.get("region");
	        		pmanufacturer = part.get("manufacturer");
	        		pdescription = part.get("description");
	        		pwiri = part.get("wiri");
	        		pwisb = part.get("wisb");
	        		if (StringUtils.isBlank(pwisb)) {
	        			pwisb = "";
	        		}
	        		pthreshold = part.get("threshold");
	        		if (StringUtils.isBlank(pthreshold)) {
	        			pthreshold = "";
	        		}
	        		pstatus = part.get("alertStatus");
	        		preason = part.get("reason");
	        		if (StringUtils.isBlank(preason)) {
	        			preason = "";
	        		}
	        }
        %>
        
        <form method="POST" action="/reparo/inventorymanagement/setthreshold"
        onsubmit="return validateForm()">
        <br/><br/>
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Manufacturer Part Number &nbsp;&nbsp;</b></td>
        		<% if (StringUtils.isNotBlank(pnumber)) { %>
        			<td style="padding-bottom:20px;">
        			<input id="partnumber" type="hidden" name="partnumber" value="<%=pnumber%>"> <%=pnumber%>
        			</td>
        		<% } else { %>
        			<td>
        			<input id="partnumber" type="text" name="partnumber" class="input-xlarge" placeholder="Ex: THNSN896" required>
        			</td>
        		<% } %>
        	</tr>
        	<tr valign=top><td><b>Region</b></td>
        		<% if (StringUtils.isNotBlank(pregion)) { %>
        			<td style="padding-bottom:20px;">
        			<input id="region" type="hidden" name="region" value="<%=pregion%>"> <%=pregion%>
        			</td>
        		<% } else { %>
        			<td>
        			<div class="selectregion" style="display:inline">
		        <select id="region" name="region">
		        		<option value="">--Select--</option>
		        		<option value="LVS">LVS</option>
		        		<option value="RNO">MCC/RNO</option>
		        		<option value="SLC">SLC</option>
		        </select>
		        </div>
		        </td>
        		<% } %>
	    	</tr>
	    	<tr valign=top><td><b>Manufacturer</b></td>
	    		<% if (StringUtils.isNotBlank(pmanufacturer)) { %>
        			<td style="padding-bottom:20px;">
        			<input id="manufacturer" type="hidden" name="manufacturer" value="<%=pmanufacturer%>"> <%=pmanufacturer%>
        			</td>
        		<% } else { %>
        			<td>
        			<input id="manufacturer" type="text" name="manufacturer" class="input-xlarge" placeholder="Ex: Toshiba" required>
        			</td>
        		<% } %>
        	</tr> 
        	     	
        	<tr valign=top><td><b>Description</b></td>
	    		<% if (StringUtils.isNotBlank(pdescription)) { %>
        			<td style="padding-bottom:20px;">
        			<input id="description" type="hidden" name="description" value="<%=pdescription%>"> <%=pdescription%>
        			</td>
        		<% } else { %>
        			<td>
        			<input id="description" type="text" name="description" class="input-xlarge" placeholder="Ex: SSDR;1.92TB;SATA;2.5;SDSK" required>
        			</td>
        		<% } %>
        	</tr>
        	
        	<tr valign=top><td><b>WIRI Count</b></td><td style="padding-bottom:20px;">
            <input id="wiri" type="hidden" name="wiri" value="<%=pwiri%>"> <%=pwiri%>
        	</td></tr>
        	
        	<tr valign=top><td><b>WISB Count</b></td><td>
            <input id="wisb" type="text" name="wisb" class="input-xlarge" value="<%=pwisb%>" required>
        	</td></tr>
        	
        	<tr valign=top><td><b>Threshold</b></td><td>
            <input id="threshold" type="text" name="threshold" class="input-xlarge" value="<%=pthreshold%>" required>
        	</td></tr>
        	
        	<tr valign=top><td><b>Enable Alerting</b></td><td>
        		<% if (StringUtils.equalsIgnoreCase(pstatus, "enabled")) { %>
        			<input type="checkbox" name="enable" value="true" checked>
        		<% } else { %>
        			<input type="checkbox" name="enable" value="true">
        		<% } %>
        		<br/><br/>
        	</td></tr>
        	
        	<tr valign=top><td><b>Reason</b></td><td>
            <input id="reason" type="text" name="reason" class="input-xlarge" value="<%=preason%>">
        	</td></tr>

        </table>

        <br/><br/>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <% if (result != null) {
	        int status = it.getStatus().getStatusCode();
			if(status == 200){ %>
					<br>
					<h4><%=it.getStatus().getMessage() %></h4>
			<% } %>
		<% } %>

    </div>
</div>

<script type="text/javascript">
	
	function validateForm() {
		if($('#partnumber').val() == '') {
			alert('Please enter the manufacturer part number.');
			return false;
		}
		if($('#region').val() == '') {
			alert('Please select the region.');
			return false;
		}
		if($('#wisb').val() == '') {
			alert('Please enter the parts wisb count.');
			return false;
		}
		if($('#threshold').val() == '') {
			alert('Please enter the parts threshold.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>