<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="partscheckin" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Parts Check-in
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a>
		</span>
        
        <form method="POST" action="/reparo/inventorymanagement/partscheckin"
        onsubmit="return validateForm()">
        <br/>
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Action</b></td><td>
            <select id="action" name="action">
	            <option value="-1">--select action--</option>
	            <option value="create">Create/Update</option>
	            <option value="delete">Delete</option>
            </select>
        </td></tr>
        <tr valign=top><td><b>Serial Number*</b></td><td>
            <input id="serial" type="text" name="serial" class="input-xlarge" placeholder="Ex: 17HS1037TB1V" required>
        	</td></tr>
        	<tr valign=top><td><b>Manufacturer Part Number*</b></td><td>
            <input id="partnumber" type="text" name="partnumber" class="input-xlarge" placeholder="Ex: THNSN896" required>
        	</td></tr>
        	<tr valign=top><td><b>Inventory Type*</b></td><td>
            <input id="inventorytype" type="text" name="inventorytype" class="input-xlarge" placeholder="Ex: IW/OOW" required>
        	</td></tr>
        	<tr valign=top><td><b>Inventory Subtype</b></td><td>
        		<input type="checkbox" name="subtype1" value="NoRestriction"> NoRestriction &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype2" value="eBayReUse"> eBayReUse &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype3" value="IH4WSsupportContract"> IH4WSsupportContract &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype4" value="IH4WSpartsOnly"> IH4WSpartsOnly &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype5" value="DELL"> DELL &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype6" value="DELL-OOW"> DELL-OOW &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype7" value="HP"> HP &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype8" value="HP-OOW"> HP-OOW <br/><br/>
	        	<input type="checkbox" name="subtype9" value="SMC"> SMC &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype10" value="SMC-OOW"> SMC-OOW &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype11" value="HYVE"> HYVE &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype12" value="HYVE-OOW"> HYVE-OOW &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype13" value="QCT"> QCT &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype14" value="QCT-OOW"> QCT-OOW &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype15" value="Inventec"> Inventec &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype16" value="Inventec-OOW"> Inventec-OOW &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype17" value="TYAN"> TYAN &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype18" value="TYAN-OOW"> TYAN-OOW &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype19" value="MITAC"> MITAC &nbsp;&nbsp;
	        	<input type="checkbox" name="subtype20" value="MITAC-OOW"> MITAC-OOW<br/>
        	</td></tr>
        	<tr valign=top><td><b>Lot Number</b></td><td>
            <input id="lot" type="text" name="lot" class="input-xlarge">
            </td></tr>      	
            <tr valign=top><td><b>Category*</b></td><td>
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
            </td></tr>       	
        	<tr valign=top><td><b>Component Units</b></td><td>
            <input id="units" type="text" name="units" class="input-xlarge" placeholder="Ex: 1.92TB">
        	</td></tr>
        	<tr valign=top><td><b>Manufacturer</b></td><td>
            <input id="manufacturer" type="text" name="manufacturer" class="input-xlarge" placeholder="Ex: Toshiba">
        	</td></tr>
        	<tr valign=top><td><b>Part FRU</b></td><td>
            <input id="partfru" type="text" name="partfru" class="input-xlarge">
        	</td></tr>
        	<tr valign=top><td><b>Part SKU</b></td><td>
            <input id="partsku" type="text" name="partsku" class="input-xlarge">
        	</td></tr>
        	<tr valign=top><td><b>Description</b></td><td>
            <input id="description" type="text" name="description" class="input-xlarge" placeholder="Ex: SSDR;1.92TB;SATA;2.5;SDSK">
        	</td></tr>
        	<tr valign=top><td><b>Location</b></td><td>
            <input id="location" type="text" name="location" class="input-xlarge" placeholder="Ex: LVS">
        	</td></tr>
        	<tr valign=top><td><b>Purpose</b></td><td>
            <input id="purpose" type="text" name="purpose" class="input-xlarge" placeholder="Ex: Spare parts/faulty replacement">
        	</td></tr>
        	<tr valign=top><td><b>Comment</b></td><td>
            <input id="comment" type="text" name="comment" class="input-xlarge">
        	</td></tr>
        	<tr valign=top><td><b>Order Number</b></td><td>
            <input id="ordernumber" type="text" name="ordernumber" class="input-xlarge">
        	</td></tr>
        	<tr valign=top><td><b>DC Site</b></td><td>
            <input id="dcsite" type="text" name="dcsite" class="input-xlarge" placeholder="Ex: MCC10">
        	</td></tr>
        	<tr valign=top><td><b>Locker Cage</b></td><td>
            <input id="lockercage" type="text" name="lockercage" class="input-xlarge">
        	</td></tr>
        	<tr valign=top><td><b>Rack Shelf</b></td><td>
            <input id="rackshelf" type="text" name="rackshelf" class="input-xlarge">
        	</td></tr>
        	<tr valign=top><td><b>Ship Date</b></td><td>
            <input id="shipdate" type="text" name="shipdate" class="input-xlarge" placeholder="yyyy-MM-dd">
        	</td></tr>
        	<tr valign=top><td><b>Tracking Number</b></td><td>
            <input id="trackingnumber" type="text" name="trackingnumber" class="input-xlarge" placeholder="Ex: 1Z60V1370300658931">
        </td></tr>
        	<tr valign=top><td><b>Server SKU</b></td><td>
            <input id="serversku" type="text" name="serversku" class="input-xlarge" placeholder="Ex: P2G4; P3G5">
        </td></tr>
        </table>

        <br/><br/>
        <a id="link" onclick="toggleTable();">Vendor Details (If Vendor_Part_Number exists)</a>
        <br/><br/>
        <table border=0 id="mapTable" cellpadding=2 cellspacing=2 style="display:none;">
            	<tr valign=top><td><b>Vendor</b></td><td>
                <input id="vendor" type="text" name="vendor" class="input-xlarge" placeholder="Ex: Dell">
        	    </td></tr>
        		    <tr valign=top><td><b>Vendor Part Number</b></td><td>
            <input id="vendorpartnumber" type="text" name="vendorpartnumber" class="input-xlarge" placeholder="Ex: XRNN2">
        	        </td></tr>
        		<tr valign=top><td><b>Vendor Alternate Part Number</b></td><td>
                <input id="vendoraltpartnumber" type="text" name="vendoraltpartnumber" class="input-xlarge">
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
		if($('#action').val() == '-1') {
			alert('Please select the action.');
			return false;
		}
		if($('#serial').val() == '') {
			alert('Please enter the serial number.');
			return false;
		}
		if($('#partnumber').val() == '') {
			alert('Please enter the manufacturer part number.');
			return false;
		}
		if($('#inventorytype').val() == '') {
			alert('Please enter the inventory type.');
			return false;
		}
		if($('#category').val() == '-1') {
			alert('Please select the category.');
			return false;
		}
		return true;
	}	
	function toggleTable() {
	    var mTable = document.getElementById("mapTable");
	    mTable.style.display = (mTable.style.display == "table") ? "none" : "table";
	}	
</script>

<%@include file="../../apifooter.jsp"%>