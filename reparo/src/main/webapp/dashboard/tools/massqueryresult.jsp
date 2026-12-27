<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No assets associated with the rack.
<% } else {
    int onprobation = result.countEntities("healthstatus", "OnProbation");
    boolean supportedaz = Validator.supportedAvailabilityZone(it.getLabel(),
    		StateServer.getInstance().getAllAvailabilityZones());
%>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><br/><div class="btn btn-small btn-warning" onclick="saveFile()"><h4>Download</h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead>
    	<tr>
    		<th></th><th>Asset ID</th><th>Location</th><th>SKU</th><th>Serial</th><th>FQDN</th><th>State</th><th>Compute Type</th><th>LomIP</th><th>LomIP Pingable</th><th>Asset Health Status</th><th>IP</th><th>NodeServer Pingable</th><th>Asset Status</th><th>Admin Status</th><th>Ticket</th>
        </tr>
    </thead>
    <tbody id="massqueryresult">
    	<%
    		int row = 0;
   	 		for (Entity entity : result.getResult()) {
        		row++;
    	%>
        <tr valign=top><td><%=row%></td>
        	<td nowrap>
            	<a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=entity.get(StateConstants.RACKID)%>/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a>
        	</td>
        	<td><%=entity.get(StateConstants.RACKID)%></td>
        	<td><%=entity.get(StateConstants.SKU)%></td>
        	<td><%=entity.get(StateConstants.SERIAL)%></td>
        	<td><%=entity.get(StateConstants.HOSTNAME)%></td>
        	<td><%=StringUtils.defaultString(entity.get(StateConstants.STATE))%></td>
        	<td><%=StringUtils.defaultString(entity.get(StateConstants.COMPUTETYPE))%></td>
        	<td><%=StringUtils.defaultString(entity.get(StateConstants.LOMIP))%></td>
        	
        	<% 	String pingable = StringUtils.defaultString(entity.get("lomip_pingable"));
        		if (pingable!=null && pingable.equals("true")) {
        	%>
        			<td class="alert-success"><%=pingable%></td>
        	<%
        		}
        		else if (pingable!=null && pingable.equals("false")) {
        	%>
        			<td class="alert-error"><%=pingable%></td>
        	<%	
        		} else {
        		
        	%>
        			<td><%=pingable%></td>
        	<%  } %>
        	
        	<%
        		String assetHealthStatus = StringUtils.defaultString(entity.get("asset_healthstatus"));
        		if (assetHealthStatus!=null && assetHealthStatus.equals("healthy")) {
        	%>
        			<td class="alert-success"><%=assetHealthStatus%></td>
        	<%
        		}
        		else if (assetHealthStatus!=null && !assetHealthStatus.isEmpty()) {
        	%>
        			<td class="alert-error"><%=assetHealthStatus%></td>
        	<%	
        		} else {
        	%>	
        			<td><%=assetHealthStatus%></td>
        	<%  } %>
        	
        	<td><%=StringUtils.defaultString(entity.get(StateConstants.IP))%></td>
        	
        	<%
        		String nodeserverpingable = StringUtils.defaultString(entity.get("nodeserver_pingable"));
        		if (nodeserverpingable!=null && nodeserverpingable.equals("true")) {
        	%>
        			<td class="alert-success"><%=nodeserverpingable%></td>
        	<%
        		}
        		else if (nodeserverpingable!=null && nodeserverpingable.equals("false")) {
        	%>
        			<td class="alert-error"><%=nodeserverpingable%></td>
        	<%	
        		} else {
        	%>	
        			<td><%=nodeserverpingable%></td>
        	<%  } %>
        	
        	
        	<%
        		String assetstatus = StringUtils.defaultString(entity.get("assetstatus"));
        		if (assetstatus!=null && assetstatus.equals("live")) {
        	%>
        			<td class="alert-success"><%=assetstatus%></td>
        	<%
        		}
        		else if (assetstatus!=null && assetstatus.equals("prep")) {
        	%>
        			<td class="alert-warn"><%=assetstatus%></td>
        	<%
        		}
        		else if (assetstatus!=null && !assetstatus.isEmpty()) {
        	%>
        			<td class="alert-error"><%=assetstatus%></td>
        	<%	
        		} else {
        	%>	
        			<td><%=assetstatus%></td>
        	<%  } %>
        	
        	<%
        		String adminstatus = StringUtils.defaultString(entity.get("adminstatus"));
        		if (adminstatus!=null && adminstatus.equals("NORMAL")) {
        	%>
        			<td class="alert-success"><%=adminstatus%></td>
        	<%
        		}
        		else if (adminstatus!=null && !adminstatus.isEmpty()) {
        	%>
        			<td class="alert-error"><%=adminstatus%></td>
        	<%	
        		} else {
        	%>	
        			<td><%=adminstatus%></td>
        	<%  } %>
        	
        	<td>
        		<a onClick="$('body').addClass('loading');" href="<%=PaasContext.getProperty("snow.portal.uri")%><%=ServletUtils.urlEncode(entity.get(StateConstants.TICKET))%>"><%=StringUtils.defaultString(entity.get(StateConstants.TICKET))%></a>
        	</td>
        </tr>
    <% } %>
    </tbody>
    </table>
<% } %>
</div>
<script type="text/javascript">
    $.tablesorter.addWidget({
        id: "indexCol",
        // format is called when the on init and when a sorting has finished
        format: function(table) {
            // loop all tr elements and set the value for the first column
            for(var i=0; i <= table.tBodies[0].rows.length; i++) {
                $("tbody tr:eq(" + (i - 1) + ") td:first",table).html(i);
            }
        }
    });
    $("#dTable").tablesorter({sortList: [[0,0]], widgets: ['indexCol'], headers: { 9: { sorter: "text" } } } );
    $("[rel=tooltip]").tooltipster({contentAsHTML: true});
	function saveFile() {
		var data = [];
		var tableObj = document.getElementById("dTable");
		for (var i = 0; i < tableObj.rows.length; i++) {
			var lines = [];
			for (var j = 0; j < tableObj.rows[i].cells.length; j++) {
				lines[j] = tableObj.rows[i].cells[j].innerText; 
			}
			data.push(lines);
		}
		var csvContent = "data:text/csv;charset=utf-8,";
		data.forEach(function(infoArray, index) {
			dataString = infoArray.join(",");
			csvContent += index < data.length ? dataString + "\n" : dataString;

		});
		var encodedUri = encodeURI(csvContent);
		window.open(encodedUri);
	}
</script>
<%@include file="../../apifooter.jsp"%>
