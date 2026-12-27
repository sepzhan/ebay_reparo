<%@page import="java.util.Map" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.multisku.SKUHelper" %>
<%@page import="com.ebay.cloud.reparo.index.SearchIndex" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>

<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>



<script type="text/javascript">	
    function validateForm() {
    	if($('#query').attr("checked")) {
    		if ($('#jobname').val() == "updateharvest") {
    			alert('Please excute this job in text input mode');
    			return false;
    		}
			$('#assets').val("");
			var cbs = document.getElementsByTagName('input');
			for(var i=0; i < cbs.length; i++) {
			  if(cbs[i].type == 'checkbox' && cbs[i].id!='checkAll' && cbs[i].checked) {
			    if(cbs[i].value!=''){    	    	  
			  	  if($('#assets').val() != '') {
			  	  	$('#assets').val($('#assets').val()+","+cbs[i].value);
			  	  }else{
			  	  	$('#assets').val(cbs[i].value);  
			  	  }
			    }
			  }
			}
    	}
    	if($('#assets').val() == '') {
			alert('Please enter one or more assets');
			return false;
		}
    	
    	
		if ($('#jobname').val() == "-1") {
			alert("Please select a job option.");
			return false;
		}else if ($('#jobname').value == 'disablec3hv' && !(document.getElementById('offboard1').checked || document.getElementById('offboard2').checked)) {
			alert("Please select the offboard option.");
			return false;
		}		
		return true;
	}

    function toggleFWUpgradeMode(jobName) {
		var modeDiv = document.getElementById('fwupgrademodeconditional');
		if (modeDiv == null) {
			return;
		}
		modeDiv.style.display = (jobName == 'fwoobupgradejob') ? 'block' : 'none';
	}
    
    function swithAll() {  
    	
	  var cbs = document.getElementsByTagName('input');
   	  for(var i=0; i < cbs.length; i++) {
   	    if(cbs[i].type == 'checkbox' && cbs[i].id.startsWith('cb_')) {
   	      if(cbs[i].checked){
   	    	cbs[i].checked=false;
   	      }else{
   	    	cbs[i].checked=true;  
   	      }
   	    }
   	  }		
	}
    
    function disableAllCheckbox() {      	
		var cbs = document.getElementsByTagName('input');
		for(var i=0; i < cbs.length; i++) {
		  if(cbs[i].type == 'checkbox' && cbs[i].id.startsWith('cb_')) {
		    cbs[i].disabled=true;
		  }
		}
		
		var checkall = document.getElementById('checkAll');
		checkall.disabled=true;
  	}
    
    function enableAllCheckbox() {      	
		var cbs = document.getElementsByTagName('input');
		for(var i=0; i < cbs.length; i++) {
		  if(cbs[i].type == 'checkbox' && cbs[i].id.startsWith('cb_')) {
		    cbs[i].disabled=false;
		  }
		}
		
		var checkall = document.getElementById('checkAll');
		checkall.disabled=false;
  	}
    
    
    $("#sTable").tablesorter({headers: {0: {sorter: false}}});
    function buildfilterContent() {
    	var filter = "";
    	var sel = $('select').filter(function(){
    		if(this.id.startsWith('selector-') && this[this.selectedIndex].value!='all'){    			
    			return true;
    		}else{
    			return false;
    		}
    	}).get();
    	
    	for(var i=0; i < sel.length; i++) {
    		var name = sel[i].name;
    		var value = sel[i][sel[i].selectedIndex].value;
    		if (name == "rackid"){
      			value = value.replace(new RegExp(':', 'g'),'__');
      	  	}
   	     	if(i == 0){
   	    		filter=name+":="+value;
   	        }else{
   	    		filter+=(","+name+":="+value);  
   	        }        	  
		}    	
    	window.location.href = "/reparo/search/assets/**?filter="+filter;    	
    	
    }
    
</script>
<%
ArrayList<String> rackIdList=new ArrayList<String>();
ArrayList<String> cosList=new ArrayList<String>();
ArrayList<String> rrList=new ArrayList<String>();
ArrayList<String> computeTypeList=new ArrayList<String>();
SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex("", IndexManager.TYPEAHEAD_INDEX);            
if (sindex != null && sindex.getList() != null) {
	for (Entity entity : sindex.getList()) {
		if (IndexManager.RACK.equals(entity.getType())) {
			rackIdList.add(entity.get(StateConstants.RACKID));
		}else if(IndexManager.ASSET.equals(entity.getType())){
			String cos = entity.get(StateConstants.CLASS_OF_SERVICE);
			if(!cosList.contains(cos)){
				cosList.add(cos);
			}			
			String rr = entity.get(StateConstants.RESERVED_RESOURCE);
			if(!rrList.contains(rr)){
				rrList.add(rr);
			}
			String ct = entity.get(StateConstants.COMPUTETYPE);
			if(!computeTypeList.contains(ct)){
				computeTypeList.add(ct);
			}			
		}
	}
}
Collections.sort(rackIdList);


EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
String skuFilterValue= null;
String rackidFilterValue= null;
String datacenterFilterValue= null;
String ticketedFilterValue= null;
String classOfServiceFilterValue= null;
String reservedResourceFilterValue= null;
String computetypeFilterValue= null;
String adminstatusFilterValue= null;
String healthstatusFilterValue= null;
String biosmatchFilterValue = null;
String bmsmatchFilterValue = null;
String harvestFilterValue = null;

if(it!=null){
	String filterString = it.getFilter();
	String[] filters = new String[]{};
	if(filterString!=null && filterString.length()>0 && !filterString.equalsIgnoreCase("none")){
		filters = filterString.split(",");
	}
	for (String filter: filters){
		String key = filter.substring(0, filter.indexOf(":="));
		if(key.equalsIgnoreCase("sku")){
			skuFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("datacenter")){
			datacenterFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("ticketed")){
			ticketedFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("classOfService")){
			classOfServiceFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("reservedResource")){
			reservedResourceFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("computetype")){
			computetypeFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("adminstatus")){
			adminstatusFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("healthstatus")){
			healthstatusFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("biosmatch")){
			biosmatchFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("bmcmatch")){
			bmsmatchFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("harvest")){
			harvestFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("rackid")){
			rackidFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
			if(rackidFilterValue.indexOf("__")>-1){
				rackidFilterValue=rackidFilterValue.replaceAll("__", ":");
			}
		}
	}
}
%>


<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Run Selected Job on Multiple Assets
        </div>    
        <div class="box-table"><div class="content-inner">        
        
        <table border=0 cellpadding=2 cellspacing=2>
        <tr><td colspan="8">Please select input type:&nbsp;<input type="radio" name="searchtype" id="assetinput" value="assetinput" onclick="$('#query').attr('checked', false);$('#assets').val('');$('#sTable').hide();$('#search0').hide();$('#search1').hide();$('#search2').hide();$('#search3').hide();$('#search10').hide();$('#search11').hide();$('#search4').hide();$('#assettext1').show();$('#assettext2').show();">Text</input>&nbsp;&nbsp;<input type="radio" name="searchtype" id="query" value="query" onclick="$('#query').attr('checked', true);$('#assets').val('');$('#assettext1').hide();$('#assettext2').hide();$('#sTable').show();$('#search0').show();$('#search1').show();$('#search2').show();$('#search3').show();$('#search4').show();$('#search10').show();$('#search11').show();">Query</input><hr/></td></tr>
        

    <tr id="search0"><td colspan="8">Please select Assets from search result by following filters. This tool kicks off the selected Job on all the assets selected.
        </td></tr>
    <tr id="search1" valign=top><td><b>SKU&nbsp;</b></td><td width="30%">
    <select id="selector-sku" name="sku" >
		<%
		HashMap biosVersionMap = new HashMap(); 
		SKUHelper helper = new SKUHelper();
		List<Entity> entities = helper.getAllSkuList();	
	    for (Entity sku : entities) {
	    	if(sku!=null && sku.get(StateConstants.BIOS_VERSIONS)!=null){
	    		try{
			    	String version = JSONObject.fromObject(sku.get(StateConstants.BIOS_VERSIONS)).get("latestversion").toString();
			    	biosVersionMap.put(sku.getName(), version);
	    		}catch(Exception ignore){}
	    	}
		%>
		<option 
			value="<%=StringUtils.defaultString(sku.getName())%>" <%if(skuFilterValue!=null&&skuFilterValue.equalsIgnoreCase(sku.getName())){%>selected<%}%>><%=StringUtils.defaultString(sku.getName())%></option>
		
		<%} %>
		<option value="all" <%if(skuFilterValue==null){%>selected<%}%>>All</option>
		
	</select> </td> 
	<td nowrap><b>Rack ID&nbsp;</b></td> <td width="30%">
    <select id="selector-rackid" name="rackid">
		<%				
        for (String key : rackIdList) {       			
        %>
			<option value="<%=key%>" <%if(rackidFilterValue!=null&&rackidFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>
		
		<%} %>
		<option value="all" <%if(rackidFilterValue==null){%>selected<%}%>>All</option>
		
	</select> </td>  
	<td><b>COS&nbsp;</b></td><td width="20%">
        
        <select id="selector-cos" name="classOfService" style="width:100px">
		<%				
        for (String key : cosList) {       			
        %>
			<option value="<%=key%>" <%if(classOfServiceFilterValue!=null&&classOfServiceFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>
		
		<%} %>
		<option value="all" <%if(classOfServiceFilterValue==null){%>selected<%}%>>All</option>
		
		</select> </td>  
		<td><b>Ticketed&nbsp;</b></td><td width="20%">
        
        <select id="selector-ticketed" name="ticketed" style="width:100px">
		<option value="yes" <%if(ticketedFilterValue!=null&&ticketedFilterValue.equalsIgnoreCase("yes")){%>selected<%}%>>Yes</option>
		<option value="no" <%if(ticketedFilterValue!=null&&ticketedFilterValue.equalsIgnoreCase("no")){%>selected<%}%>>No</option>
		<option value="all" <%if(ticketedFilterValue==null){%>selected<%}%>>All</option>
		
		</select> </td>
    </tr>
    <tr>
    <td colspan="8" id="search11">&nbsp;</td>
    </tr>
    
    <tr id="search2" valign=top><td><b>Reserved Resource</b></td><td width="30%">
        
        <select id="selector-reservedresource" name="reservedResource">
		<%				
        for (String key : rrList) {       			
        %>
			<option value="<%=key%>" <%if(reservedResourceFilterValue!=null&&reservedResourceFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>
		
		<%} %>
		<option value="all" <%if(reservedResourceFilterValue==null){%>selected<%}%>>All</option>
		
		</select> </td>   
		<td><b>COMPUTE TYPE</b></td><td width="30%">
        <select id="selector-computetype" name="computetype">
		
        <%				
        for (String key : computeTypeList) {       			
        %>
			<option value="<%=key%>" <%if(computetypeFilterValue!=null&&computetypeFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>
		
		<%} %>
		<option value="all" <%if(computetypeFilterValue==null){%>selected<%}%>>All</option>
		</select> </td>  
		<td><b>Admin Status</b></td><td width="20%">
        <select id="selector-adminstatus" name="adminstatus" style="width:100px">
		<option value="normal" <%if(adminstatusFilterValue!=null&&adminstatusFilterValue.equalsIgnoreCase("normal")){%>selected<%}%>>Normal</option>
		<option value="sacheck" <%if(adminstatusFilterValue!=null&&adminstatusFilterValue.equalsIgnoreCase("sacheck")){%>selected<%}%>>SACheck</option>
		<option value="all" <%if(adminstatusFilterValue==null){%>selected<%}%>>All</option>
		</select> </td> 
		<td><b>Health Status</b></td><td width="20%">
        <select id="selector-healthstatus" name="healthstatus" style="width:100px">
		<option value="healthy" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("healthy")){%>selected<%}%>>Healthy</option>
		<option value="maintenance" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("maintenance")){%>selected<%}%>>Maintenance</option>
		<option value="seedetail" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("seedetail")){%>selected<%}%>>SeeDetail</option>
		<option value="all" <%if(healthstatusFilterValue==null){%>selected<%}%>>All</option>
		</select> </td>     	
    </tr>
    <tr>
    <td colspan="8" id="search10">&nbsp;</td>
    </tr>
    <tr id="search3" valign=top>
    	<td><b>BIOS Version</b></td><td width="30%">
        
        <select id="selector-biosmatch" name="biosmatch">
		<option value="yes" <%if(biosmatchFilterValue!=null&&biosmatchFilterValue.equalsIgnoreCase("yes")){%>selected<%}%>>Compliant</option>
		<option value="no" <%if(biosmatchFilterValue!=null&&biosmatchFilterValue.equalsIgnoreCase("no")){%>selected<%}%>>Not Compliant</option>
		<option value="all" <%if(biosmatchFilterValue==null){%>selected<%}%>>All</option>
		</select> </td>   
		<td><b>BMC Version</b></td><td width="30%">
        <select id="selector-bmcmatch" name="bmcmatch">
		<option value="yes" <%if(bmsmatchFilterValue!=null&&bmsmatchFilterValue.equalsIgnoreCase("yes")){%>selected<%}%>>Compliant</option>
		<option value="no" <%if(bmsmatchFilterValue!=null&&bmsmatchFilterValue.equalsIgnoreCase("no")){%>selected<%}%>>Not Compliant</option>
		<option value="all" <%if(bmsmatchFilterValue==null){%>selected<%}%>>All</option>
		</select> </td>  
		<td><b>Pending Harvest</b></td><td width="20%">
        <select id="selector-harvest" name="harvest" style="width:100px">
		<option value="yes" <%if(harvestFilterValue!=null&&harvestFilterValue.equalsIgnoreCase("yes")){%>selected<%}%>>Yes</option>
		<option value="no" <%if(harvestFilterValue!=null&&harvestFilterValue.equalsIgnoreCase("no")){%>selected<%}%>>No</option>
		<option value="all" <%if(harvestFilterValue==null){%>selected<%}%>>All</option>
		</select> </td>  
		<td> </td> <td ></td>     	
    </tr>
    <tr id="search4" >
        <td  align="right" colspan="8"><input class="btn btn-primary" type="button" onclick="buildfilterContent();" value="Search"><hr/></td>
    </tr>
    </table>
        
        <form method="POST" action="/reparo/tools/executejobinbulk" onsubmit="return validateForm();">
        <table>        
        <tr id="assettext1"><td colspan="8">Please provide Asset IDs as input. This tool kicks off the selected Job on all the assets entered.
        </td></tr>
        <tr id="assettext2"><td><b>Assets </b></td><td colspan="7">
            <textarea name="AssetIDs" id="assets" class="span10" rows="15" placeholder="ASSET00999999,ASSET00999998" style="width: 500px;"></textarea>
		</td></tr>
        <tr valign=top><td><b>Job</b></td><td colspan="7">
			<select id="jobname" name="job" onchange="toggleFWUpgradeMode(this.value);">
            <option value="-1">--select one--</option>
			<option value="syncticket">Sync Ticket</option>
			<option value="closeactivefaults">Close AHFDB Faults</option>
            <option value="registerasset">Bootstrap Asset Job</option>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="unbootstrap">UnBootstrap Asset Job</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="flipstatushv">Modify Status (Health, Admin, Asset)</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="setmanagedby">Modify ManagedBy</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="setreservedresource">Modify Reserved Resource</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="psuvalidate">Validate PSU</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) ||
            		AuthManager.getInstance().isBulkDelete((String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
                <option value="deletecompute">Delete Compute</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="deregisterironic">Deregister From Ironic</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="disablec3hv">Disable C3 Hypervisors</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="enablec3hv">Enable C3 Hypervisors</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
				<option value="fwoobupgradejob">FWOOBUpgradeJob</option>
			<% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="firmwareupgrade">Firmware Upgrade TO WISB</option>
            <%}%> 
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="fixnodelomrecursive">Fix Node Lom recursively</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) ||
            		"true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) ) { %>
                <option value="hwvalidate">Hardware Validation</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) ||
            		"true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) ) { %>
                <option value="hwvalidateext">Hardware Validation(Extended)</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="markhealthy">Mark Healthy (Only changes status)</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="offboardc3hypervisor">Offboard C3 Hypervisors</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="powercycle">Powercycle Asset</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="poweroff">Poweroff Asset</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="poweron">Poweron Asset</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="pxeboot">Pxeboot Asset</option>
            <% } %>   
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="fixasset">Fix Asset(As Shark)</option>
            <% } %> 
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="fixassetnochange">Fix Asset(No Status Change)</option>
            <% } %> 
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="healthyasset">MRVH Asset</option>
            <% } %>                                  
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="reboothv">Reboot Server</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
				<option value="powerreading">Add to Power Reading</option>
			<% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="sethealth">Set Health Value</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="setcapstate">Set Capacity State</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="setsubstate">Set Capacity Substate</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) || StringUtils.containsIgnoreCase("knikolov",(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
                <option value="synccapstates">Sync Capacity States</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="updateharvest">Update Harvest Value</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="tessexitmaintenance">Tess Unset Proactive Maintenance</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="tesssetmaintenance">Tess Set Proactive Maintenance</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            	<option value="tesspoweroff">Tess Power off</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="tessuncordon">Tess Uncordon</option>
            <% } %>
			<%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
				<option value="tesscordon">Tess Cordon</option>
			<% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="canceljob">Cancel Job(Owner Only)</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="resetesx">Reset ESX Job</option>
            <% } %>
            <%if (false && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="faultyesxmigrate">FaultyESXMigrate</option>
            <% } %>
            </select>
            </td></tr>
        <tr valign=top><td><b>Reason or Ticket or Input&nbsp;</b></td><td colspan="7">
           <input id="reason" type="text" name="reason" style="width: 450px;" placeholder="Enter the Reason/TRACE ticket(CR/RESTR)/Input Value" required>
        </td></tr>
        </table>

		<div style="display:none;" id="syncticket">
			<table border=0 cellpadding=2 cellspacing=2>
				<tr valign=top><td><b>Days</b></td>
					<td>
						<input id="window" type="text" name="days" class="input-xlarge" value="60">
					</td></tr>
			</table>
		</div>
        <div style="display:none;" id="flipstatusconditional">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Health Status</b></td><td>
            <select id="healthstatus" name="healthstatus">
            <option value="">-- No Change --</option>
            <% for (StateServerUtil.HEALTHSTATUS status : StateServerUtil.HEALTHSTATUS.values()) {%>
                 <option value="<%=status.toString()%>"><%=status.toString()%></option>
            <% } %>
        </select>
        </td></tr>
        <tr valign=top><td><b>Admin Status</b></td><td>
            <select id="adminstatus" name="adminstatus">
            <option value="">-- No Change --</option>
            <% for (StateServerUtil.ADMINSTATUS status : StateServerUtil.ADMINSTATUS.values()) {%>
                 <option value="<%=status.toString()%>"><%=status.toString()%></option>
            <% } %>
        </select>
        </td></tr>
        <tr valign=top><td><b>Asset Status</b></td><td>
            <select id="assetstatus" name="assetstatus">
            <option value="">-- No Change --</option>
            <% for (StateServerUtil.ASSETSTATUS status : StateServerUtil.ASSETSTATUS.values()) {%>
                 <option value="<%=status.toString()%>"><%=status.toString()%></option>
            <% } %>
        </select>
        </td></tr>
        </table>
        </div>
        
        <div style="display:none;" id="flipmanagedbyconditional">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Managed By</b></td><td>
            <select id="owner" name="owner">            
	            <option value="tess" selected>Tess</option>
	            <option value="ironic">Ironic</option>
	            <option value="stratus">Stratus</option>
        	</select>
        </td></tr>        
        </table>
        </div>

		<div style="display:none;" id="fwupgrademodeconditional">
		<table border=0 cellpadding=2 cellspacing=2>
		<tr valign=top><td><b>FWOOBUpgrade Mode</b></td><td>
			<select id="fwupgrademode" name="fwupgrademode" style="width:360px;">
				<option value="parallel" selected>Parallel - run sequential batches of up to 16 assets</option>
				<option value="serial">Serial - kick off one FWOOBUpgradeJob for all assets</option>
			</select>
		</td></tr>
		</table>
		</div>

        <div style="display:none;" id="flipreservedresource">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Reserved Resource</b></td><td>
            <select id="reservedresource" name="reservedresource">
<%--            <form id="rr-form" method="post" enctype="multipart/form-data">--%>
<%--                <input id="rr-rackid" type="hidden" name="rackid" value="<%=hasset.get(StateConstants.RACKID)%>">--%>
<%--                <input id="rr-assetid" type="hidden" name="assetid" value="<%=hasset.getName()%>">--%>
<%--                <select id="rr-name" name="reservedresource">--%>
                    <%
                        List<Entity> reservedResourceList = null;
//                        if(hasset.getSingleChild("reservedResources") != null) {
//                            reservedResourceList = hasset.getSingleChild("reservedResources").getChildren("reservedResourceList");
//                        } else {
                            EntityResult reservedResources = StateServer.getInstance().getAllReservedResources(StateServer.SOURCE.DEFAULT);
                            Collections.sort(reservedResources.getResult());
                            reservedResourceList = reservedResources.getResult();
//                        }
                        for (Entity rr: reservedResourceList) { %>
<%--                    <option value="<%=rr.getName()%>" <% if (rr.getName().equals(hasset.get(StateConstants.RESERVED_RESOURCE))) { out.write("selected"); } %>><%=rr.getName()%></option>--%>
                    <option value="<%=rr.getName()%>" ><%=rr.getName()%></option>
                    <% } %>
                </select>
<%--            </form>--%>
        </td></tr>
        </table>
        </div>

        <div style="display:none;" id="flippsuticketcreate">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Create PSU Ticket</b></td><td>
            <select id="psuticket" name="psuticket">            
	            <option value="1" selected>Yes</option>
	            <option value="0">No</option>
        	</select>
        </td></tr>        
        </table>
        </div>
        
        <div style="display:none;" id="harvestparttype">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Harvest Part Type</b></td><td>
            <select id="harvestcomponent" name="harvestcomponent">            
	            <option value="Disk" selected>Disk</option>
	            <option value="Memory">Memory</option>
	            <option value="CPU">CPU</option>
	           	<option value="Motherboard">Motherboard</option>
	            <option value="Riser Card">Riser Card</option>
	            <option value="NIC">NIC</option>
	            <option value="Internal Cable">Internal Cable</option>
	            <option value="External Cable">External Cable</option>
	            <option value="GPU">GPU</option>
	            <option value="PSU">PSU</option>
	            <option value="Raid Card">Raid Card</option>
	            <option value="Raid Battery / Cap">Raid Battery / Cap</option>
	            <option value="Raid Cache Module">Raid Cache Module</option>
	            <option value="CMOS Battery">CMOS Battery</option>
	            <option value="Fan">Fan</option>
	            <option value="SAS Cable">SAS Cable</option>
	            <option value="Disk Backplane">Disk Backplane</option>
	            <option value="CPU Heatsink">CPU Heatsink</option>
	            <option value="SFP">SFP</option>
	            <option value="Power Distribution Board">Power Distribution Board</option>
	            <option value="Chassis Backplane">Chassis Backplane</option>
	            <option value="Chassis and Blade Full Swap">Chassis and Blade Full Swap</option>
	            <option value="Power Shelf BC (Block Controller)">Power Shelf BC (Block Controller)</option>
	            <option value="Power Shelf IM (Infrastructure Module)">Power Shelf IM (Infrastructure Module)</option>
	            <option value="Power Shelf MC (Management Controller)">Power Shelf MC (Management Controller)</option>
	            <option value="Full Server Replacement">Full Server Replacement</option>
	            <option value="Chassis">Chassis</option>
	            <option value="Other">Other</option>
        	</select>
        </td></tr>        
        </table>
        </div>
        
        <div style="display:none;" id="tesssetmaintenanceinput">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Duration</b></td>
        <td>
        	<input id="window" type="text" name="window" class="input-xlarge" value="" placeholder="Maintenance duration in mins">
        </td></tr>        
        </table>
        </div>
        
        <div style="display:none;" id="selectconditional">
	    <input type="radio" id="offboard1" name="offboard" value="offboard allowed"> Disable HV - offboard will be allowed
  		</br>
  		<input type="radio" id="offboard2" name="offboard" value="dont offboard"> Disable HV - don't offboard
        </div>
        
        <div style="display:none;" id="conditional">
  		</br><b>Change Request</b>
  		<a rel="popover"  data-content="A valid Change Request ID that is approved by your Manager!"><i class="icon-question-sign"></i></a>
  		<input id="ticketid" type="text" name="ticketid" value="" placeholder="CHNGE28842015">
  		</div>
  		
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        
        
        </div></div>
        
        <%        
        if (it!=null && result != null && it.getFilter()==null) {
			int status = it.getStatus().getStatusCode();
			if(status == 200){
				if(result.getResult()!=null && result.getResult().size()>0 && StringUtils.equalsIgnoreCase(result.getResult().get(0).getType(),"psuvalidate")){
		%>
				<br>
				<h4> Output:</h4>
				<table border=1 cellpadding=2 id="sTable2">
				<tr><th>Asset ID</th>
				<th>Asset Tag</th><th>Asset SN#</th><th>Parent Tag</th><th>Parent SN#</th><th>Parent Model</th> <th>Blacklisted</th>
				<th>BMC Issue</th> <th>Health Status</th><th>Compute Type</th><th>PSU Alerted</th><th>Rack ID</th>				
				<th>Alert Date</th><th>Checked Current Status</th><th>Data Center</th><th>Lom IP</th><th>Manufacturer</th><th>Owner</th>
				<th>RR</th><th>SKU</th><th>Breakfix Ticket</th><th>PSU Ticket</th>				
				</tr>
					<% for (Entity job : result.getResult()) {  %>					
						<tr>
							<td><%=job.getName()%></td>
							<td><%=job.get("AssetTag")%></td>
							<td><%=job.get("AssetSN#")%></td>
							<td><%=job.get("ParentTag")%></td>
							<td><%=job.get("ParentSN#")%></td>
							<td><%=job.get("ParentModel")%></td>
							<td><%=job.get("Blacklisted")%></td>
							<td><%=job.get("BMCStatus")%></td>
							<td><%=job.get("healthstatus")%></td>
							<td><%=job.get("computetype")%></td>
							<td><%=job.get("PSUAlerted")%></td>
							<td><%=job.get("rackid")%></td>
							<td><%=job.get("AlertDate")%></td>
							<td><%=job.get("CheckedCurrentStatus")%></td>
							<td><%=job.get("datacenter")%></td>
							<td><%=job.get("lomip")%></td>
							<td><%=job.get("manufacturer")%></td>
							<td><%=job.get("owner")%></td>
							<td><%=job.get("reservedResource")%></td>
							<td><%=job.get("sku")%></td>
							<td><%=job.get("BreakfixTicket")%></td>
							<td><%=job.get("PSUTicket")%></td>	
						</tr>
					<% } %>
				</table>
				<a href="#" id="export3" style="text-decoration:none;color:#000;background-color:#ddd;border:1px solid #ccc;padding:2px;">Download</a>
				<script>
					$("#export3").on('click', function (event) {
					    exportTableToCSV.apply(this, [$('#sTable2'), 'export.csv']);
					});
				</script>
			<%	} else { %>
				<br>
				<h4> Output:</h4>
				<table border=1 cellpadding=2>
					<% boolean isNotJob = StringUtils.equalsIgnoreCase(result.getResult().get(0).getType(),"syncticket") || StringUtils.equalsIgnoreCase(result.getResult().get(0).getType(),"closeactivefaults");%>
						<tr>
							<th> Asset/Fqdn </th>
					<% if(isNotJob){ %>
							<th> Result </th>
					<% } else { %>
							<th> Job ID </th>
					<% } %>
						</tr>
					<% for (Entity job : result.getResult()) {  %>
						<tr><td><%=job.getName()%></td>
							<% if(isNotJob){ %>
							<td><%=job.get("result")%></td>
							<% }else { %>
								<%String jobid = job.get("jobid");
									String urlPattern = "^(http:\\/\\/|https:\\/\\/)?[a-z0-9]+([\\-\\.]{1}[a-z0-9]+)*\\.[a-z]{2,5}(:[0-9]{1,5})?(\\/.*)?$";
									Boolean isUrl = jobid.matches(urlPattern);
								if(isUrl){ %>
									<td> <a href="<%=StringUtils.replace(job.get("jobid"), "|", "%7C")%>"><%=job.get("jobid")%></a></td>
								<%}else{%>
									<td><%=job.get("jobid")%></td>
								<%}%>
							<% } %>
	
						<!--<%if(job.get("jobid")!=null && job.get("jobid").toLowerCase().contains("set health value to")){ %>
							<td><%=job.get("jobid")%></td>
						<%}else{%>
							<td> <a href="<%=StringUtils.replace(job.get("jobid"), "|", "%7C")%>"><%=job.get("jobid")%></a></td>
						<%}%>-->
						</tr>
					<% } %>
				</table>
				<%	}  
				}%>
			
		<%	} %>

<% if(it!=null && it.getFilter()!=null) {%>
	<script type='text/javascript'>
		$('#query').attr('checked', true).triggerHandler('click');	
	</script>
<%}else{%>
	<script type='text/javascript'>
		$('#assetinput').attr('checked', true).triggerHandler('click');
	</script>
<%} %>
<script>
	$('#jobname').on('change', function () {
		if (this.value == 'flipstatushv') {
	    	$("#flipstatusconditional").show();
		} else {
	    	$("#flipstatusconditional").hide();
		}
		
		if (this.value == 'setmanagedby') {
	    	$("#flipmanagedbyconditional").show();
		} else {
	    	$("#flipmanagedbyconditional").hide();
		}

		if (this.value == 'setreservedresource') {
			$("#flipreservedresource").show();
		} else {
			$("#flipreservedresource").hide();
		}
		
		if (this.value == 'psuvalidate') {
	    	$("#flippsuticketcreate").show();
		} else {
	    	$("#flippsuticketcreate").hide();
		}
		
		if (this.value == 'tesssetmaintenance') {
	    	$("#tesssetmaintenanceinput").show();
		} else {
	    	$("#tesssetmaintenanceinput").hide();
		}
		
		if (this.value == 'updateharvest') {
	    	$("#harvestparttype").show();
		} else {
	    	$("#harvestparttype").hide();
		}

		if (this.value == 'syncticket') {
			$("#syncticket").show();
		} else {
			$("#syncticket").hide();
		}

		if (this.value != null && this.value.toLowerCase() == 'fwoobupgradejob') {
	    	$("#fwupgrademodeconditional").show();
		} else {
	    	$("#fwupgrademodeconditional").hide();
		}
		toggleFWUpgradeMode(this.value);
	});
		
	$('#jobname').on('change', function () {
		if (this.value == 'disablec3hv') {
		    $("#selectconditional").show();
		} else {
		    $("#selectconditional").hide();
		}
		});
	
	var conditionalContent = $('#conditional'),
	group = $('input[type=radio][name=offboard]');
	group.change(function() {
		conditionalContent.toggle(group.filter(':checked').val() === 'dont offboard');
	}).change();
	
	function exportTableToCSV($table, filename) {
        var $rows = $table.find('tr:has(td),tr:has(th)'),

            // Temporary delimiter characters unlikely to be typed by keyboard
            // This is to avoid accidentally splitting the actual contents
            tmpColDelim = String.fromCharCode(11), // vertical tab character
            tmpRowDelim = String.fromCharCode(0), // null character

            // actual delimiter characters for CSV format
            colDelim = '","',
            rowDelim = '"\r\n"',

            // Grab text from table into CSV formatted string
            csv = '"' + $rows.map(function (i, row) {
                var $row = $(row), $cols = $row.find('td,th');

                return $cols.map(function (j, col) {
                    var $col = $(col), text = $col.text();

                    return text.replace(/"/g, '""'); // escape double quotes

                }).get().join(tmpColDelim);

            }).get().join(tmpRowDelim)
                .split(tmpRowDelim).join(rowDelim)
                .split(tmpColDelim).join(colDelim) + '"',



            // Data URI
            csvData = 'data:application/csv;charset=utf-8,' + encodeURIComponent(csv);

            console.log(csv);

            if (window.navigator.msSaveBlob) { // IE 10+
                //alert('IE' + csv);
                window.navigator.msSaveOrOpenBlob(new Blob([csv], {type: "text/plain;charset=utf-8;"}), "csvname.csv")
            } 
            else {
                $(this).attr({ 'download': filename, 'href': csvData, 'target': '_blank' }); 
            }
    }
	
</script>

<%if(it!=null && it.getFilter()!=null && result!=null){ %>
<hr>
	<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>		
	    <tr><td colspan="12">	    
	        Filter is <b>"<%=it.getFilter().replaceAll("__",":")%>"</b>.&nbsp;&nbsp;    
	    <b><%=result.getTotalNum()%></b> assets found with this filter in index.
	    
	    <a href="#" id="export2" style="text-decoration:none;color:#000;background-color:#ddd;border:1px solid #ccc;padding:2px;">Download</a>

	    
	    </td></tr>	    
	    <tr><th><input id="checkAll" type="checkbox" onchange="swithAll();" <%if(skuFilterValue==null && rackidFilterValue==null){%>disabled<%}%>></th><th>SKU</th><th>Rack</th><th>Asset</th><th>COS</th>
	        <th>Resource</th><th>Compute Type</th>
	        <th>Admin Status</th><th>Health Status</th><th>Ticketed</th><th>Bios WIRI</th><th>Bios WISB</th><th>Bmc WIRI</th><th>Bmc WISB</th><%if(harvestFilterValue!=null&&harvestFilterValue.equalsIgnoreCase("yes")){%><th>Harvest</th><th>HarvestDate</th><th>AssetStatus</th><th>Disposition</th><%}%><th>Model</th></tr></thead><tbody>
	      
	    <%	    
	    	for (Entity search : result.getResult()) {
	       
	        pageContext.setAttribute("entity", search);
	    %>
	        <tr valign=top >
	        <td><input id="cb_<%=search.get(StateConstants.ASSETID)%>"  <%if(skuFilterValue==null && rackidFilterValue==null){%>disabled<%}%> value="<%=search.get(StateConstants.ASSETID)%>" type="checkbox"></td>
	        <td nowrap><%=search.get(StateConstants.SKU)%></td>
	        <td nowrap><a href="/reparo/racks/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a></td>
	        <td nowrap><a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a></td>
	        <%-- <% if (search.contains(StateConstants.TICKET)) { %>
	            <span style="display:none">ticket</span>
	            <% pageContext.setAttribute("ticket", search.get(StateConstants.TICKET)); %>
	            <%@include file="../helpers/ticket.jsp"%>
	        <% } else { %>
	            <span style="display:none">none</span>
	        <% } %>
	        <% if (search.contains(StateConstants.FAULT)) { %>
	            <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
	        <% } %>
	        </td> --%>
	        <td><%=search.get(StateConstants.CLASS_OF_SERVICE)%></td>
	        <td><%=StringUtils.defaultString(search.get(StateConstants.RESERVED_RESOURCE))%></td>        
	        <td><%=StringUtils.defaultString(search.get(StateConstants.COMPUTETYPE))%></td>
	        <td><%=StringUtils.defaultString(search.get(StateConstants.ADMINSTATUS))%></td>        
	        <td><%=StringUtils.defaultString(search.get(StateConstants.HEALTHSTATUS))%></td>
	        <td><%=StringUtils.defaultString(search.contains(StateConstants.TICKET)?"yes":"no")%></td>
	        <td><%=search.get(StateConstants.BIOSVERSION)%></td>
	        <td><%=search.get(StateConstants.BIOSVERSION_WISB)%></td>
	        <td><%=search.get(StateConstants.BMCVERSION)%></td>
	        <td><%=search.get(StateConstants.BMCVERSION_WISB)%></td>
	        <%if(harvestFilterValue!=null&&harvestFilterValue.equalsIgnoreCase("yes")){%>
	        <td><%=search.get(StateConstants.HARVEST_PART)%></td>
	        <td><%=search.get(StateConstants.HARVEST_DATE)%></td>
	        <td><%=search.get(StateConstants.ASTATUS)%></td>
	        <td><%=search.get(StateConstants.DISPOSITION)%></td>
	        <%}%>
	        <td><%=search.get(StateConstants.MODEL)%></td>
	        </tr>
	    <%}%>
	</tbody></table>
	<script>
	$("#export2").on('click', function (event) {
	    exportTableToCSV.apply(this, [$('#sTable'), 'export.csv']);
	});
	</script>
<%}else if(it!=null && it.getFilter()!=null){%>
<hr>
	<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>		
	    <tr><td colspan="12">	    
	        Filter is <b>"<%=it.getFilter().replaceAll("__",":")%>"</b>.&nbsp;&nbsp;    
	    <b>0</b> assets found with this filter in index.
	    </td></tr>	
	    </thead>
	</table>
<%}%>
    </div>
</div>
<%@include file="../../apifooter.jsp"%>
