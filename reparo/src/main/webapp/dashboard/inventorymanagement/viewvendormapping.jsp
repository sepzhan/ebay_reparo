<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.inventorymanagement.InventoryManagementDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="viewvendormapping" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> View Vendor-Manufacturer Parts Mapping
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> <br/>
		    <a href="/dashboard/inventorymanagement/vendormapping.jsp">Create/Update Mapping</a> <br/>
		    <a href="/dashboard/inventorymanagement/vendormapping.jsp"> </a> <br/>
		</span>

			<%List<Entity> mList = InventoryManagementDao.viewExistingVendorMapping();%>

        <form>
        <br/><br/>

		<%if (mList.size() > 0) { %>
        <table id="table1" border=0 cellpadding=2 cellspacing=2 class="tablesorter table table-bordered table-striped table-condensed">
			<thead>
				<tr>
					<th>Manufacturer</th>
					<th>Manufacturer Part Number</th>
					<th>Vendor</th>
					<th>Vendor Part Number</th>
					<th>Vendor Alternate Part Number</th>
					<th>PartFRU</th>
					<th>PartSKU</th>
					<th>Server SKU</th>
					<th>Modified By</th>
					<th>Date Modified</th>
				</tr>
			</thead>
			<tbody>
				<% for (Entity mentry : mList) {  %>
				<tr>
					<td><%=mentry.get("manufacturer")%></td>
					<td><%=mentry.get("mPartNumber")%></td>
					<td><%=mentry.get("vendor")%></td>
					<td><%=mentry.get("vendorPartNumber")%></td>
					<td><%=mentry.get("vendorAltPartNumber")%></td>
					<td><%=mentry.get("partFru")%></td>
					<td><%=mentry.get("partSku")%></td>
					<td><%=mentry.get("serverSku")%></td>
					<td><%=mentry.get("user")%></td>
					<td><%=mentry.get("dateModified")%></td>
				</tr>
				<% } %>
			</tbody>
		</table> 
  		<% } else { %>
			<p>No mapping data found.</p>
		<% } %>
		
        </form>
        </div></div>

    </div>
</div>

<script type="text/javascript">
    $("#table1").tablesorter({sortList: [[9,1]]});
</script>

<%@include file="../../apifooter.jsp"%>