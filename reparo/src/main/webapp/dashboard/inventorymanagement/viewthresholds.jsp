<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.inventorymanagement.InventoryManagementDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="viewthresholds" />
</jsp:include>
<div class="resultdata">
    <div class="span12" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> View/Update Threshold Data
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());

        %>
        <div class="box-table"><div class="content-inner">
        
        <% String msg = it.getStatus().getMessage();%>
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> <br/>
		    <% if (!StringUtils.equalsIgnoreCase(msg, "no-filter")) { %>
		     	<a href="/reparo/inventorymanagement/wirireport">All Regions Report</a> <br/>
		    <% } %>
		    <!-- <a href="/reparo/inventorymanagement/processalertdata/new/new">Add New Part</a> <br/> -->
		</span>
		
	<% if (result == null) { %>
		<p>No wiri/threshold data found.</p>
	<% } else { %>
		
        <form>
        <br/><br/>      
        <% List<Entity> mList = result.getResult();
        if (mList.size() > 0) { %>
        <table class="table table-condensed table-nonfluid"><tbody>
        <tr>
        <td><b>Region &nbsp;&nbsp;</b></td>
        <% if (StringUtils.equalsIgnoreCase(msg, "no-filter")) { %>		
			<td style="text-align:center"><div class="btn btn-warning btn-small" onclick="filterContent('SLC');"><h4>SLC</h4></div></td>
		    	<td style="text-align:center"><div class="btn btn-success btn-small" onclick="filterContent('LVS');"><h4>LVS</h4></div></td>
		    <td style="text-align:center"><div class="btn btn-danger btn-small" onclick="filterContent('RNO');"><h4>RNO</h4></div></td>
	    <% } else { %> 
		    <td style="text-align:center"><div class="btn btn-info btn-small" onclick="filterContent(<%=msg%>);"><h4><%=msg%></h4></div></td>	    
	 	<% } %>
	 	</tr>
	    </table>
	    <br/>
	    
        <table id="table1" border=0 cellpadding=2 cellspacing=2 class="tablesorter table table-bordered table-striped table-condensed">
			<thead>
				<tr>
					<th>Manufacturer Part Number</th>
					<th>Manufacturer</th>
					<th>Description</th>
					<th>Region</th>
					<th>WIRI Count <a rel="popover" data-content="Refreshed by cron once a day"><i class="icon-info-sign"></i></a></th>
					<th>WISB Count</th>
					<th>Threshold</th>
					<th>Threshold(Predicted)</th>
					<th>Date Modified</th>
					<th>Modified By</th>
					<th>Alert Status</th>
					<th>Reason</th>
					<th>Action</th>
				</tr>
			</thead>
			<tbody>
				<% for (Entity mentry : mList) {
					String partNumber = mentry.get("partNumber");
					String region = mentry.get("region");
					String wiri = mentry.get("wiri");
					String status = mentry.get("alertStatus");
				%>
					<tr>
						<td><%=partNumber%></td>
						<td><%=mentry.get("manufacturer")%></td>
						<td><%=mentry.get("description")%></td>
						<td><%=region%></td>
						<% if (StringUtils.equals(wiri, "0") && !InventoryManagementDao.partNumberExists(partNumber)) { 
							wiri += " (NEW)";
						} %>
						<td><%=wiri%></td>
						<td><%=mentry.get("wisb")%></td>
						<td><%=mentry.get("threshold")%></td>
						<td><%=mentry.get("threshold_predicted")%></td>
						<td><%=mentry.get("date_modified")%></td>
						<td><%=mentry.get("user")%></td>
						<td><%=status%></td>
						<td><%=mentry.get("reason")%></td>
						<td><a onclick="return confirm('Are you sure you want to update threshold data?');" href="/reparo/inventorymanagement/processalertdata/<%=partNumber%>/<%=region%>"><small><i class="icon-edit"></i>edit</small></a></td>
					</tr>
				<% } %>
			</tbody>
		</table>
		
		<!--
		<table border=1 cellpadding=2 cellspacing=2>
			<tr>
				<td width="5%" style="text-align:center"><a href="/reparo/inventorymanagement/processalertdata/new/new">+ ADD NEW PART</a></td>
			</tr>
		</table>
		-->
		
  		<% } else { %>
			<p>No wiri/threshold data found.</p>
		<% } %>
		
        </form>
        <% } %>
        </div></div>

    </div>
</div>

<script type="text/javascript">

  $("#table1").tablesorter({sortList: [[8,1]]});
  
  function filterContent(value) {
  		window.location.href = "/reparo/inventorymanagement/wirireport?region="+value;
  }
    
</script>

<%@include file="../../apifooter.jsp"%>