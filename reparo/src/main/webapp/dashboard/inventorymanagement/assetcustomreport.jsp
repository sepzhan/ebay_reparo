<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.List" %>
<%@page import="java.util.TreeSet" %>
<%@page import="java.util.Map" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.scheduler.DescribeUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="assetcustomreport" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<span style="float:right">
    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> &nbsp;/&nbsp;
    <a href="/dashboard/inventorymanagement/assetcustomreport.jsp">Asset Report</a>
</span>
<h3>Custom Inventory Report For An Asset</h3>
<% if (result == null) { %>
	<br/>
	<table border=0 cellpadding=2 cellspacing=2>     
		<tr valign=top><td><b>Asset*</b></td>
			<td><input id="assetid" type="text" name="assetid" class="input-xlarge" placeholder="ASSET00123456" value="" required></td>
		</tr>
		<tr valign=top><td><b>Part Category</b></td><td>
		    <div class="selectcategory" style="display:inline">
		    <select id="category" name="category">
			    <option value="-1">--select category--</option>
		        <option value="Battery">Battery</option>
		        <option value="BP">BP</option>
		        <option value="Cable">Cable</option>
		        <option value="Chassis Enclosure">Chassis Enclosure</option>
		        <option value="CPU">CPU</option>
		        <option value="Disk">Disk</option>
		        <option value="Fan">Fan</option>
		        <option value="FCB">FCB</option>
		        <option value="Interposer">Interposer</option>
		        <option value="MB">MB</option>
		        <option value="Memory">Memory</option>
		        <option value="NIC">NIC</option>
		        <option value="PDB">PDB</option>
		        <option value="PowerBay">PowerBay</option>
		        <option value="PSU">PSU</option>
		        <option value="RAID CTRL">RAID CTRL</option>
		        <option value="Riser">Riser</option>
		        <option value="SAS">SAS</option>
		        <option value="SLED">SLED</option>
		    </select>
		    </div>
	    </td></tr>
	    <tr valign=top><td><b>Inventory Type</b></td><td>
		    <div class="selectitype" style="display:inline">
			    <select id="itype" name="itype">
				    <option value="">--Select--</option>
				    <option value="IW">In warranty</option>
				    <option value="OOW">Out of warranty</option>
			    </select>
		    </div>
	    </td></tr>
	    <tr valign=top><td><b>Inventory Subtype</b></td>
	    	<td><input id="subtype" type="text" name="subtype" class="input-xlarge" placeholder="NoRestriction HP-OOW" value=""></td>
	    </tr>
	    <tr valign=top><td><b>Manufacturer Part Number</b></td><td>
	    	<input id="partnumber" type="text" name="partnumber" class="input-xlarge" placeholder="Filter by Part Number. Ex: KHK6XLSE1T92" value="">
	    </td></tr>
	    <tr valign=top><td><b>Vendor Part Number</b></td><td>
	    	<input id="vpn" type="text" name="vpn" class="input-xlarge" placeholder="Filter by Vendor Part Number. Ex: TOS-MG04SCA60EE" value="">
	    </td></tr>
	    <tr valign=top><td><b>Location</b></td><td>
	    	<input id="location" type="text" name="location" class="input-xlarge" placeholder="Filter by Location. Ex: LVS" value="">
	    </td></tr>
	    <tr valign=top><td><b>Description</b></td><td>
	    	<input id="description" type="text" name="description" class="input-xlarge" placeholder="Filter by Description. Ex: DIMM" value="">
	    </td></tr>
	</table>
	<br/>
	<div>
		<a href="#" class="btn btn-primary" onClick="customReport()">Build Report</a>
	</div>    
<% } else { %>    
	<% 
	Entity metadata = result.getMetadata();	
	int skip = 0;
	int limit = 1000;
	String skipstr = metadata.get("skip");
	String limitstr = metadata.get("limit");
	String totalstr = metadata.get("total");
	int total = Integer.parseInt(totalstr);
	if (!StringUtils.isBlank(skipstr)) {
	    try {
	        skip = Integer.parseInt(skipstr);
	    } catch (Exception nfe) {
	        //ignore
	    }
	}
	if (!StringUtils.isBlank(limitstr)) {
	    try {
	        limit = Integer.parseInt(limitstr);
	    } catch (Exception nfe) {
	        //ignore
	    }
	}
	
	String assetid = metadata.get("assetid");
	String filter = metadata.get("filter");
	String ufilter = filter.replaceAll(" && ", ",");%>
	
    <table class="table table-condensed table-nonfluid"><tbody>
    <tr>
    <td><b>Filters</b></td><td><%=filter%></td>
    </tr>
    <tr>
    <td style="text-align:center"><b>Total Parts</b></td><td><div class="btn btn-info btn-small"><h4><%=totalstr%></h4></div></td>
    </tr>
    </table>
    <br/>
    
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr>
    <th>Part Serial Number</th>
    <th>Part Manufacturer</th>
    <th>Manufacturer Part Number</th>
    <th>Part Vendor</th>
    <th>Vendor Part Number</th>
    <th>Inventory Type</th>
    <th>Inventory Subtype</th>
    <th>Category</th>
    <th>Part FRU</th>
    <th>Part SKU</th>
    <th>Description</th>    
    <th>Date Added</th>
    <th>Added By</th>
	<th>Location</th>
 	<th>Lot Number</th>
 	<th>DC Site</th>
 	<th>Locker Cage</th>
 	<th>Rack Shelf</th>
 	<th>Ship Date</th>
 	<th>Order Number</th>
 	<th>Tracking Number</th>
 	<th>Suitable SKU</th>
 	<th>Status</th>
	</tr>
	</thead><tbody>
    <% 
    for (Entity part : result.getResult()) { 
    		String serial = part.get("part_serial_number");
    		String status = part.get("status");
    %>
        <tr valign=top>
        <% if(StringUtils.equals(status, "available")) { %>
        	<td nowrap><a href="/dashboard/inventorymanagement/partscheckout.jsp?serial=<%=serial%>&assetid=<%=assetid%>"><%=serial%></a></td>
        <% } else { %>
			<td nowrap><%=serial%></td>
		<% } %>
		<td><%= part.get("part_manufacturer")%></td>
        <td><%= part.get("manufacturer_part_number")%></td>
        <td><%= part.get("part_vendor")%></td>
        <td><%= part.get("vendor_part_number")%></td>
        <td><%= part.get("inventory_type")%></td>
        <td><%= part.get("inventory_subtype")%></td>
        <td><%= part.get("category")%></td>
        <td><%= part.get("partfru")%></td>
        <td><%= part.get("partsku")%></td>
        <td><%= part.get("description")%></td>
        <td><%= part.get("date_added")%></td>
        <td><%= part.get("added_by")%></td>
   		<td><%= part.get("location")%></td>
      	<td><%= part.get("lot_number")%></td>
      	<td><%= part.get("dcSite")%></td>
      	<td><%= part.get("lockercage")%></td>
      	<td><%= part.get("rackshelf")%></td>
      	<td><%= part.get("shipdate")%></td>
      	<td><%= part.get("ordernumber")%></td>
      	<td><%= part.get("trackingnumber")%></td>
      	<td><%= part.get("suitablesku")%></td>
      	<td><%=status%></td>
	</tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter({sortList: [[11,1]]});
    </script>
    
    <% if (total > 0) { %>
	    <small>Showing <%=Integer.toString(skip + 1)%> to <%=Integer.toString(limit)%></small>
	<% } %>
	<% if (total > limit) { %>
	    &nbsp; &nbsp;
	    <small><a href="/reparo/inventorymanagement/assetcustomreport?filter=<%=ufilter%>&skip=<%=Integer.toString(skip + 1000)%>&limit=<%=Integer.toString(limit + 1000)%>">More Records...</a></small>
	<% } %>
	<br/><br/>
	<div><a target=_blank href="/reparo/inventorymanagement/assetcustomreport?filter=<%=ufilter%>&skip=0&limit=<%=totalstr%>&output=csv">Download Full Report</a></div>
	
<% } %>
</div>
	

<script type="text/javascript">

function customReport() {
	
	var filter = "";
	
	//get the assetid
	var assetid = $('#assetid').val();
	if (assetid != undefined && assetid != '') {
		filter +="assetid:"+assetid;
	} else {
		alert("Please input assetid");
		return false;
	}
	
	//get the category
	var category = $(".selectcategory option:selected").val();
	if (category != '-1') {
		filter +=",category:"+category;
	}
	
	//get the inventory type
	var itype = $(".selectitype option:selected").val();
	if (itype != '') {
		filter +=",itype:"+itype;
	}
	
	//get the subtype
	var subtype = $('#subtype').val();
	if (subtype != undefined && subtype != '') {
		filter +=",subtype:"+subtype;
	}
	
	//get the PN
	var partnumber = $('#partnumber').val();
	if (partnumber != undefined && partnumber != '') {
		filter +=",partnumber:"+partnumber;
	}
	
	//get the VPN
	var vpn = $('#vpn').val();
	if (vpn != undefined && vpn != '') {
		filter +=",vpn:"+vpn;
	}
	
	//get the location
	var location = $('#location').val();
	if (location != undefined && location != '') {
		filter +=",location:"+location;
	}
	
	//get the description
	var description = $('#description').val();
	if (description != undefined && description != '') {
		filter +=",description:"+description;
	}
	
	window.location.href = "/reparo/inventorymanagement/assetcustomreport?filter="+filter;
}

</script>
<%@include file="../../apifooter.jsp"%>
