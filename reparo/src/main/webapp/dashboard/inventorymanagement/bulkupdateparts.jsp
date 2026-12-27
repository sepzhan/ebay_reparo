<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="bulkupdateparts" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Update Parts In Bulk
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a>
		</span>
		
        Please provide the serial numbers of the parts to be updated.
        <br/><br/>
		<form method="POST" action="/reparo/inventorymanagement/bulkupdate" onsubmit="return validateForm()">
			<table border=0 cellpadding=2 cellspacing=2>
				<tr valign=top>
					<td><b>Parts &nbsp;&nbsp;&nbsp;&nbsp;</b></td>
					<td><textarea name="sns" id="sns" class="span8" rows="10" placeholder="PARTSN01,PARTSN02" required style="width: 500px;"></textarea></td>
				</tr>
				<tr valign=top>
				   <td><b>Location</b></td>
				   <td><input id="location" type="text" name="location" class="input-xlarge" placeholder="Ex: LVS">
	        	</td></tr>
	        	<tr valign=top>
	        	   <td><b>DC Site</b></td>
	        	   <td><input id="dcsite" type="text" name="dcsite" class="input-xlarge" placeholder="Ex: MCC10">
	        	</td></tr>
	        	<tr valign=top>
	        	   <td><b>Locker Cage</b></td>
	        	   <td><input id="lockercage" type="text" name="lockercage" class="input-xlarge">
	        	</td></tr>
	        	<tr valign=top>
	        	   <td><b>Rack Shelf</b></td>
	        	   <td><input id="rackshelf" type="text" name="rackshelf" class="input-xlarge">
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
	        	<tr valign=top>
		        	<td><b>Inventory Subtype</b></td>
		        	<td>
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
		        	<input type="checkbox" name="subtype20" value="MITAC-OOW"> MITAC-OOW <br/><br/>
	        	</td></tr>
	        	<tr valign=top><td><b>Category</b></td><td>
		        	<input id="category" type="text" name="category" class="input-xlarge" placeholder="Ex: Disk" value="">
		    	</td></tr>
		    	<tr valign=top><td><b>Description</b></td><td>
			       <input id="description" type="text" name="description" class="input-xlarge" placeholder="Ex: DIMM" value="">
			   	</td></tr>
			   	<tr valign=top><td><b>Order Number</b></td><td>
			       <input id="ordernumber" type="text" name="ordernumber" class="input-xlarge">
			   	</td></tr>
			   	<tr valign=top><td><b>Vendor</b></td><td>
			       <input id="vendor" type="text" name="vendor" class="input-xlarge">
			   	</td></tr>
			   	<tr valign=top><td><b>Manufacturer</b></td><td>
			       <input id="manufacturer" type="text" name="manufacturer" class="input-xlarge">
			   	</td></tr>
			   	<tr valign=top><td><b>vendorPN</b></td><td>
			       <input id="vendorpn" type="text" name="vendorpn" class="input-xlarge">
			   	</td></tr>
			   	<tr valign=top><td><b>manufacturerPN</b></td><td>
			       <input id="manufacturerpn" type="text" name="manufacturerpn" class="input-xlarge">
			   	</td></tr>
			   	<tr valign=top><td><b>partFRU</b></td><td>
			       <input id="partfru" type="text" name="partfru" class="input-xlarge">
			   	</td></tr>
			   	<tr valign=top><td><b>SCTASK Number</b></td><td>
			       <input id="ticket" type="text" name="ticket" class="input-xlarge" placeholder="Ex: SCTASK0123456">
			   	</td></tr>
			   	<tr valign=top><td><b>AssetID</b></td><td>
			       <input id="asset" type="text" name="asset" class="input-xlarge">
			   	</td></tr>
			   	<tr valign=top><td><b>Installed By</b></td><td>
			       <input id="installedby" type="text" name="installedby" class="input-xlarge">
			   	</td></tr>
			</table>
			<br>

			<input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
		</form>
		</div></div>
			
		<% if (result != null) {
	        int status = it.getStatus().getStatusCode(); %>
			<br>
			<h4><%=it.getStatus().getMessage() %></h4>
		<% } %>
        
    </div>
</div>

<script type="text/javascript">
	
	function validateForm() {
		if($('#sns').val() == '') {
			alert('Please enter the serial numbers of parts to be updated.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>
