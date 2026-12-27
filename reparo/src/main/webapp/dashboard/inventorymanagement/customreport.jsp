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
    <jsp:param name="header" value="customreport" />
</jsp:include>
<div class="resultdata">
<%
String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE));
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
%>
<span style="float:right">
    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a> &nbsp;/&nbsp;
    <a href="/reparo/inventorymanagement/customreport">Report</a>
</span>
<h3>Custom Inventory Reporting</h3>
<% if (result == null) { %>
	<% String msg = it.getStatus().getMessage();
	if (StringUtils.contains(msg, "no-filter")) { %>
	    <br/>
	    <table border=0 cellpadding=2 cellspacing=2>
	        
	    <tr valign=top><td><b>Part Status*</b></td><td>
	        <div class="selectstatus" style="display:inline">
	        <select id="status" name="status">
	        		<option value="-1">--Select--</option>
	        		<option value="any">Any</option>
	        		<option value="available">Available</option>
	        		<option value="installed">Installed</option>
	        		<option value="pending">Pending</option>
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
	    <tr valign=top><td><b>Serial Number(s)</b></td>
	    	<!-- <td><textarea name="serial" id="serial" class="span8" rows="5" placeholder="PARTSN01&#10;PARTSN02&#10;PARTSN03" style="width: 300px;"></textarea></td> -->
	        <td><input id="serial" type="text" name="serial" class="input-xlarge" placeholder="PARTSN01 PARTSN02 PARTSN03" value=""></td>
	    </tr>
	    <tr valign=top><td><b>Manufacturer Part Number</b></td><td>
	        <input id="partnumber" type="text" name="partnumber" class="input-xlarge" placeholder="Filter by Part Number. Ex: KHK6XLSE1T92" value="">
	    </td></tr>
	    <tr valign=top><td><b>Vendor Part Number</b></td><td>
	        <input id="vpn" type="text" name="vpn" class="input-xlarge" placeholder="Filter by Vendor Part Number. Ex: TOS-MG04SCA60EE" value="">
	    </td></tr>
	    <tr valign=top><td><b>Part FRU</b></td><td>
	        <input id="pfru" type="text" name="pfru" class="input-xlarge" placeholder="Filter by PartFRU." value="">
	    </td></tr>
	    <tr valign=top><td><b>Part SKU</b></td><td>
	        <input id="psku" type="text" name="psku" class="input-xlarge" placeholder="Filter by PartSKU. Ex: 4131320" value="">
	    </td></tr>
	    <tr valign=top><td><b>Category</b></td><td>
	        <input id="category" type="text" name="category" class="input-xlarge" placeholder="Filter by Category. Ex: Disk" value="">
	    	</td></tr>
	    <tr valign=top><td><b>Vendor</b></td><td>
	        <input id="vendor" type="text" name="vendor" class="input-xlarge" placeholder="Filter by Vendor. Ex: Dell" value="">
	    	</td></tr>
	    	<tr valign=top><td><b>Manufacturer</b></td><td>
	        <input id="manufacturer" type="text" name="manufacturer" class="input-xlarge" placeholder="Filter by Manufacturer. Ex: Toshiba" value="">
	    	</td></tr>
		<tr valign=top><td><b>Location</b></td><td>
	       <input id="location" type="text" name="location" class="input-xlarge" placeholder="Filter by Location. Ex: LVS" value="">
	   	</td></tr>
	   	<tr valign=top><td><b>Description</b></td><td>
	       <input id="description" type="text" name="description" class="input-xlarge" placeholder="Filter by Description. Ex: DIMM" value="">
	   	</td></tr>
	   	<tr valign=top><td><b>Server Sku</b></td><td>
	        <input id="sku" type="text" name="sku" class="input-xlarge" placeholder="Filter by SKU. Ex: P2BG5-Hyve-T41S-2U-CFG" value="">
	    </td></tr>
	    <tr valign=top><td><b>Order Number</b></td><td>
			<input id="ordernumber" type="text" name="ordernumber" class="input-xlarge" placeholder="Ex: LVS01-01-400-1111" value="">
		</td></tr>
	    </table>
	    
	    <div class="selecttime" style="display:none;" id="conditional">
	  		<br/><b>Installed in &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
	  		<select id="timeframe" name="timeframe">
	        		<option value="-1">--Select--</option>
	        		<option value="7-day">7 days</option>
	        		<option value="1-month">1 month</option>
	        		<option value="3-month">3 months</option>
	        		<option value="6-month">6 months</option>
	        </select>
	    </div> 
	    <div class="selectreused" style="display:none;" id="conditional2">
		    <br/><b>Show Reused &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
		    <select id="reused" name="reused">
		    	<option value="-1">--Select--</option>
			    <option value="no">No</option>
			    <option value="yes">Yes</option>
		    </select>
	    </div>
	  	<br/>
		<div>
			<a href="#" class="btn btn-primary" onClick="customReport()">Build Report</a>
		</div>
     <% } else { %>
	    <table class="table table-condensed table-nonfluid"><tbody>
	    <tr>
	    <td><b>Filters</b></td><td><%=msg%></td>
	    </tr>
	    <tr>
	    <td style="text-align:center"><b>Total Parts</b></td><td><div class="btn btn-danger btn-small"><h4>0</h4></div></td>
	    </tr>
	    </table>
	    <br/>
	    <p>No inventory found for the filters applied.</p>
     <% } %>     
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
	
	/*PaasResponse pr = (PaasResponse)pageContext.findAttribute("it");
	String rurl = "";
	if (pr.supportsCSV() && pr.getUri() != null) { 
        rurl = pr.getUri();
        rurl += ((rurl.indexOf('?') > 0) ? "&" : "?") + "output=csv";
    }*/
	
	String filter = metadata.get("filter");
	String ufilter = filter.replaceAll(" && ", ",");%>
	
    <table class="table table-condensed table-nonfluid"><tbody>
    <tr>
    <td><b>Filters</b></td><td><%=filter%></td>
    </tr>
    <tr>
    <td style="text-align:center"><b>Total Parts</b></td><td><div class="btn btn-info btn-small"><h4><%=totalstr%></h4></div></td>
    </tr>
    <% if(StringUtils.equalsIgnoreCase(filter, "status:any")) { %>
    <tr>
    <td style="text-align:center"><b>Pending</b><br/><div class="btn btn-warning btn-small" onclick="filterContent('pending','');"><h4><%=metadata.get("pending")%></h4></div></td>
    <td style="text-align:center"><b>Available</b><br/><div class="btn btn-success btn-small" onclick="filterContent('available','');"><h4><%=metadata.get("available")%></h4></div></td>
    <td style="text-align:center"><b>Current Installed</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('installed',',reused:no');"><h4><%=metadata.get("curinstalled")%></h4></div></td>
    <td style="text-align:center"><b>All Installed</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('installed',',reused:yes');"><h4><%=metadata.get("allinstalled")%></h4></div></td>
    </tr>
    <% } %>
    </table>
    <br/>
    
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Part Serial Number</th>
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
    <th>Date Installed</th>
    <th>Check Out By</th>
	<th>Asset</th>
	<th>Asset Serial Number</th>
	<th>Asset Model</th>
	<th>Asset Manufacturer</th>
	<th>Asset Rack Location</th>
	<th>Asset SKU</th>
	<th>Ticket</th>
	<% if(filter.contains("status:installed")) { %>
		<th>Current</th>
	<% } %>
	</tr></thead><tbody>
    <% 
    for (Entity part : result.getResult()) { 
    		String serial = part.get("part_serial_number");
    		String status = part.get("status");
    %>
        <tr valign=top>
        <% if(StringUtils.equals(status, "available")) { %>
        		<td nowrap><a href="/dashboard/inventorymanagement/partscheckout.jsp?serial=<%=serial%>"><%=serial%></a></td>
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
      	<td><%= part.get("date_installed")%></td>
      	<td><%= part.get("installed_by")%></td>
      	<td><%= part.get("assetid")%></td>
      	<td><%= part.get("asset_serial_number")%></td>
      	<td><%= part.get("asset_model")%></td>
      	<td><%= part.get("asset_manufacturer")%></td>
      	<td><%= part.get("asset_rack_location")%></td>
      	<td><%= part.get("asset_sku")%></td>
      	<td><%= part.get("ticket")%></td>
      	<% if(filter.contains("status:installed")) { %>
      		<td><%= part.get("current")%></td>
      	<% } %>
	</tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter({sortList: [[10,1]]});
    </script>
    
    <% if (total > 0) { %>
	    <small>Showing <%=Integer.toString(skip + 1)%> to <%=Integer.toString(limit)%></small>
	<% } %>
	<% if (total > limit) { %>
	    &nbsp; &nbsp;
	    <small><a href="/reparo/inventorymanagement/customreport?filter=<%=ufilter%>&skip=<%=Integer.toString(skip + 1000)%>&limit=<%=Integer.toString(limit + 1000)%>">More Records...</a></small>
	<% } %>
	<br/><br/>
	<div><a target=_blank href="/reparo/inventorymanagement/customreport?filter=<%=ufilter%>&skip=0&limit=<%=totalstr%>&output=csv">Download Full Report</a></div>
	
<% } %>
</div>
	

<script type="text/javascript">
$('#status').on('change', function () {
	if (this.value == 'installed') {
	    	$("#conditional").show();
	    	$("#conditional2").show();
	} else {
    		$("#conditional").hide();
    		$("#conditional2").hide();
	}
});
function customReport() {
	function normalizeMultiValue(v) {
		if (v == undefined || v == null) {
			return v;
		}
		return ("" + v).replace(/,/g, ' ').trim();
	}
	
	var filter = "";
	
	//get the status
	var status = $(".selectstatus option:selected").val();
	if (status != '-1') {
		filter +="status:"+status;
	} else {
		alert("Please select parts status");
		return false;
	}
	
	//get the inventory type
	var itype = $(".selectitype option:selected").val();
	if (itype != '') {
		filter +=",itype:"+itype;
	}
	
	//get the subtype
	var subtype = normalizeMultiValue($('#subtype').val());
	if (subtype != undefined && subtype != '') {
		filter +=",subtype:"+subtype;
	}
		
	//get the SN
	var serial = normalizeMultiValue($('#serial').val());
	if (serial != undefined && serial != '') {
		filter +=",serial:"+serial;
	}
	
	//get the PN
	var partnumber = normalizeMultiValue($('#partnumber').val());
	if (partnumber != undefined && partnumber != '') {
		filter +=",partnumber:"+partnumber;
	}
	
	//get the VPN
	var vpn = normalizeMultiValue($('#vpn').val());
	if (vpn != undefined && vpn != '') {
		filter +=",vpn:"+vpn;
	}
	
	//get the FRU
	var pfru = normalizeMultiValue($('#pfru').val());
	if (pfru != undefined && pfru != '') {
		filter +=",pfru:"+pfru;
	}
	
	//get the SKU
	var psku = normalizeMultiValue($('#psku').val());
	if (psku != undefined && psku != '') {
		filter +=",psku:"+psku;
	}
	
	//get the category
	var category = normalizeMultiValue($('#category').val());
	if (category != undefined && category != '') {
		filter +=",category:"+category;
	}
	
	//get vendor
	var vendor = normalizeMultiValue($('#vendor').val());
	if (vendor != undefined && vendor != '') {
		filter +=",vendor:"+vendor;
	}
	
	//get manufacturer
	var manufacturer = normalizeMultiValue($('#manufacturer').val());
	if (manufacturer != undefined && manufacturer != '') {
		filter +=",manufacturer:"+manufacturer;
	}
	
	//get the location
	var location = normalizeMultiValue($('#location').val());
	if (location != undefined && location != '') {
		filter +=",location:"+location;
	}
	
	//get the description
	var description = normalizeMultiValue($('#description').val());
	if (description != undefined && description != '') {
		filter +=",description:"+description;
	}
	
	//get SKU
	var sku = normalizeMultiValue($('#sku').val());
	if (sku != undefined && sku != '') {
		filter +=",sku:"+sku;
	}
	
	//get order number
	var ordernumber = normalizeMultiValue($('#ordernumber').val());
	if (ordernumber != undefined && ordernumber != '') {
		filter +=",ordernumber:"+ordernumber;
	}
	
	//get the timeframe
	var time = $(".selecttime option:selected").val();
	if (time != '-1') {
		filter +=",dateInstalled:"+time;
	}
	
	//filter reused
	var reused = $(".selectreused option:selected").val();
	if (reused != '-1') {
		filter +=",reused:"+reused;
	}
	
	window.location.href = "/reparo/inventorymanagement/customreport?filter="+filter;
}

function filterContent(value,morefilters) {
	window.location.href = "/reparo/inventorymanagement/customreport?filter=status:"+value+morefilters;
}
</script>
<%@include file="../../apifooter.jsp"%>
