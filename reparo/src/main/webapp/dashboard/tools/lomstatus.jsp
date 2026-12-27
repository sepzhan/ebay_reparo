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
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
<%@page import="com.ebay.cloud.reparo.ipmi.IPMIStatusAccess" %>
<%@page import="com.ebay.cloud.reparo.ipmi.IPMIStatus" %>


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
    	window.location.href = "/reparo/search/assets/lomstatus?rr="+$("#selector-reservedresource option:selected").val()+"&ticketed="+$("#selector-ticketed option:selected").val()+"&adminstatus="+$("#selector-adminstatus option:selected").val()+"&healthstatus="+$("#selector-healthstatus option:selected").val()+"&rackid="+$("#selector-rackid option:selected").val()+"&sku="+$("#selector-sku option:selected").val()+"&account="+$("#selector-ipmiaccount option:selected").val()+"&errortype="+$("#selector-errortype option:selected").val()+"&filter="+filter;    	
    	
    }
    
</script>
<%
String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE)); 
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
String errorTypeFilterValue= null;
String ticketedFilterValue= null;
String accountFilterValue= null;
String reservedResourceFilterValue= null;
String adminstatusFilterValue= null;
String healthstatusFilterValue= null;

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
		}else if(key.equalsIgnoreCase("errortype")){
			errorTypeFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("ticketed")){
			ticketedFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("account")){
			accountFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("reservedResource")){
			reservedResourceFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("adminstatus")){
			adminstatusFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("healthstatus")){
			healthstatusFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("rackid")){
			rackidFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
			if(rackidFilterValue.indexOf("__")>-1){
				rackidFilterValue=rackidFilterValue.replaceAll("__", ":");
			}
		}
	}
}

long cloudmgrTotal = 0;
long cloudmgrSuccess = 0;
long cloudmgrPassFail = 0;
long cloudmgrCreFail = 0;
long cloudmgrSenFail = 0;
long cloudmgrTimeout = 0;

long consoleTotal = 0;
long consoleSuccess = 0;
long consolePassFail = 0;
long consoleCreFail = 0;
long consoleSenFail = 0;
long consoleTimeout = 0;

long rootTotal = 0;
long rootSuccess = 0;
long rootPassFail = 0;
long rootCreFail = 0;
long rootSenFail = 0;
long rootTimeout = 0;

List<IPMIStatus> sList = IPMIStatusAccess.getAllByMajorAccount();
//List<IPMIStatus> sList = new ArrayList<>();
//for (int i = 1; i <= 20; i++) {
//	IPMIStatus mockStatus = new IPMIStatus();
//	mockStatus.setAccount(i % 3 == 0 ? "cloudmgr" : (i % 3 == 1 ? "console" : "root"));
//	mockStatus.setStatus(i % 6 - 3); // Mock statuses ranging from -3 to 2
//	sList.add(mockStatus);
//}
if(sList!=null && sList.size()>0){
	for(IPMIStatus s : sList){
		switch (s.getStatus()){
			case 0:
				if(StringUtils.equalsIgnoreCase(s.getAccount(),"cloudmgr")){
					cloudmgrSuccess++;
					cloudmgrTotal++;
				}else if(StringUtils.equalsIgnoreCase(s.getAccount(),"root")){
					rootSuccess++;
					rootTotal++;
				}else{
					consoleSuccess++;
					consoleTotal++;
				}
				break;
			case 1:
				if(StringUtils.equalsIgnoreCase(s.getAccount(),"cloudmgr")){
					cloudmgrSuccess++;
					cloudmgrTotal++;
				}else if(StringUtils.equalsIgnoreCase(s.getAccount(),"root")){
					rootSuccess++;
					rootTotal++;
				}else{
					consoleSuccess++;
					consoleTotal++;
				}
				break;
			case -1:
				if(StringUtils.equalsIgnoreCase(s.getAccount(),"cloudmgr")){
					cloudmgrPassFail++;
					cloudmgrTotal++;
				}else if(StringUtils.equalsIgnoreCase(s.getAccount(),"root")){
					rootPassFail++;
					rootTotal++;
				}else{
					consolePassFail++;
					consoleTotal++;
				}
				break;
			case -2:
				if(StringUtils.equalsIgnoreCase(s.getAccount(),"cloudmgr")){
					cloudmgrCreFail++;
					cloudmgrTotal++;
				}else if(StringUtils.equalsIgnoreCase(s.getAccount(),"root")){
					rootCreFail++;
					rootTotal++;
				}else{
					consoleCreFail++;
					consoleTotal++;
				}
				break;
			case -3:
				if(StringUtils.equalsIgnoreCase(s.getAccount(),"cloudmgr")){
					cloudmgrSenFail++;
					cloudmgrTotal++;
				}else if(StringUtils.equalsIgnoreCase(s.getAccount(),"root")){
					rootSenFail++;
					rootTotal++;
				}else{
					consoleSenFail++;
					consoleTotal++;
				}
				break;
			case -9:
				if(StringUtils.equalsIgnoreCase(s.getAccount(),"cloudmgr")){
					cloudmgrTimeout++;
					cloudmgrTotal++;
				}else if(StringUtils.equalsIgnoreCase(s.getAccount(),"root")){
					rootTimeout++;
					rootTotal++;
				}else{
					consoleTimeout++;
					consoleTotal++;
				}
				break;
			default:
				if(StringUtils.equalsIgnoreCase(s.getAccount(),"cloudmgr")){
					cloudmgrSuccess++;
					cloudmgrTotal++;
				}else if(StringUtils.equalsIgnoreCase(s.getAccount(),"root")){
					rootSuccess++;
					rootTotal++;
				}else{
					consoleSuccess++;
					consoleTotal++;
				}

		}
	}
}





%>
<script>
$(function() {
    REPAROCHART.generateIpmiStatus('cloudmgrchart', <%=cloudmgrSuccess%>, <%=cloudmgrPassFail%>, <%=cloudmgrCreFail%>, <%=cloudmgrTimeout%>, <%=cloudmgrSenFail%>);
    REPAROCHART.generateIpmiStatus('consolechart', <%=consoleSuccess%>, <%=consolePassFail%>, <%=consoleCreFail%>, <%=consoleTimeout%>, <%=consoleSenFail%>);
	REPAROCHART.generateIpmiStatus('rootchart', <%=rootSuccess%>, <%=rootPassFail%>, <%=rootCreFail%>, <%=rootTimeout%>, <%=rootSenFail%>);

	$(".dialMaintenance").knob({
		readOnly: true,
		min:0,
		max:10
	});
	
	$(".dialTicketed").knob({
		readOnly: true
	});

	$( ".animated" ).each(function() {
		var dis = this;
		$({value: 0}).animate({value: $(dis).attr("value")}, {
		    duration: 1000,
		    easing:'swing',
		    step: function() 
		    {
		    	var num = new Number(this.value);
		    	var n=num.toPrecision(2);
		        $(dis).val(n).trigger('change');
		    }
		});
	});
});
</script>
<div class="row-fluid">
     <% Chart.chartIPMIAudit(scookie, out, 350); %>
</div>
<div class="content-box" style="height:840px !important">
					<div class="content-box-header">
						Account Overview
					</div>
					<div class="row-fluid">
						<div class="container-fluid content-box-main">
							<div class="row" style="justify-content: center; display: flex;padding-bottom: 10px;margin: 0px;">
								<div class="span6 box">
									<div class="box-header">
										<i class="icon-align-justify"></i>
										Couldmgr
									</div>
									<div class="box-content">
										<div class="content-inner">
											<div class="adoption">
												<div class="left" style="width:100%;border-right:none;box-shadow:none;">
													<div><%= cloudmgrTotal %></div>
													<p>Assets</p>
												</div>
											</div>
											<div id="cloudmgrchart" style="height:250px;"></div>
										</div>
									</div>
								</div>
								<div class="span6 box">
									<div class="box-header">
										<i class="icon-list"></i>
										Console
									</div>
									<div class="box-content">
										<div class="content-inner">
											<div class="adoption">
												<div class="left" style="width:100%;border-right:none;box-shadow:none;">
													<div><%= consoleTotal %></div>
													<p>Assets</p>
												</div>
											</div>
											<div id="consolechart" style="height:250px;"></div>
										</div>
									</div>
								</div>
							</div>
							<div class="row" style="justify-content: center;display: flex;padding-bottom: 10px;">
								<div class="span6 box">
									<div class="box-header">
										<i class="icon-list"></i>
										Root
									</div>
									<div class="box-content">
										<div class="content-inner">
											<div class="adoption">
												<div class="left" style="width:100%;border-right:none;box-shadow:none;">
													<div><%= rootTotal %></div>
													<p>Assets</p>
												</div>
											</div>
											<div id="rootchart" style="height:250px;"></div>
										</div>
									</div>
								</div>
							</div>
						</div>
					</div>
			</div>

<hr/>

<div class="resultdata">
    <div class="span11" style="margin:4px;width:100%">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Run Selected Job On Failure Assets
        </div>    
        <div class="box-table" ><div class="content-inner">        
        
    <table border=0 cellpadding=2 cellspacing=2 width="100%">
    <tr style="display:none;"><td colspan="8">Please select input type:&nbsp;<input type="radio" name="searchtype" id="assetinput" value="assetinput" onclick="$('#assets').val('');$('#sTable').hide();$('#search0').hide();$('#search1').hide();$('#search2').hide();$('#search3').hide();$('#assettext1').show();$('#assettext2').show();">Text</input>&nbsp;&nbsp;<input type="radio" name="searchtype" id="query" value="query" onclick="$('#assets').val('');$('#assettext1').hide();$('#assettext2').hide();$('#sTable').show();$('#search0').show();$('#search1').show();$('#search2').show();$('#search3').show();">Query</input><hr/></td></tr>
        

    <tr id="search0"><td colspan="8">Please select Assets from search result by following filters. This tool kicks off the selected Job on all the assets selected.
        </td></tr>
    <tr id="search1" valign=top><td><b>ERROR TYPE</b></td><td>
        <select id="selector-errortype" name="errortype" style="width:220px">
		<option value="-1" <%if(errorTypeFilterValue!=null&&errorTypeFilterValue.equalsIgnoreCase("-1")){%>selected<%}%>>Set Password Failed</option>
		<option value="-2" <%if(errorTypeFilterValue!=null&&errorTypeFilterValue.equalsIgnoreCase("-2")){%>selected<%}%>>No Credential</option>
		<option value="-3" <%if(errorTypeFilterValue!=null&&errorTypeFilterValue.equalsIgnoreCase("-3")){%>selected<%}%>>No Session</option>
		<option value="-9" <%if(errorTypeFilterValue!=null&&errorTypeFilterValue.equalsIgnoreCase("-9")){%>selected<%}%>>Timeout</option>
		<option value="all" <%if(errorTypeFilterValue==null||errorTypeFilterValue.equalsIgnoreCase("all")){%>selected<%}%>>All</option>
		</select> </td> 
	<td><b>&nbsp;&nbsp;&nbsp;&nbsp;IPMI Account</b></td><td>
        
        <select id="selector-ipmiaccount" name="account" style="width:180px">
		<option value="cloudmgr" <%if(accountFilterValue==null||accountFilterValue.equalsIgnoreCase("cloudmgr")){%>selected<%}%>>Cloudmgr</option>
		<option value="console" <%if(accountFilterValue!=null&&accountFilterValue.equalsIgnoreCase("console")){%>selected<%}%>>Console</option>
		<option value="root" <%if(accountFilterValue!=null&&accountFilterValue.equalsIgnoreCase("root")){%>selected<%}%>>Root</option>
		<option value="admin" <%if(accountFilterValue!=null&&accountFilterValue.equalsIgnoreCase("admin")){%>selected<%}%>>Admin</option>
		<option value="All" <%if(accountFilterValue!=null&&accountFilterValue.equalsIgnoreCase("all")){%>selected<%}%>>All</option>
		
		</select> </td> 
		<td><b>&nbsp;&nbsp;&nbsp;&nbsp;Admin Status</b></td><td>
        <select id="selector-adminstatus" name="adminstatus" style="width:100px">
		<option value="normal" <%if(adminstatusFilterValue!=null&&adminstatusFilterValue.equalsIgnoreCase("normal")){%>selected<%}%>>Normal</option>
		<option value="sacheck" <%if(adminstatusFilterValue!=null&&adminstatusFilterValue.equalsIgnoreCase("sacheck")){%>selected<%}%>>SACheck</option>
		<option value="all" <%if(adminstatusFilterValue==null){%>selected<%}%>>All</option>
		</select> </td> 
		<td><b>&nbsp;&nbsp;&nbsp;&nbsp;Health Status</b></td><td>
        <select id="selector-healthstatus" name="healthstatus" style="width:100px">
		<option value="healthy" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("healthy")){%>selected<%}%>>Healthy</option>
		<option value="maintenance" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("maintenance")){%>selected<%}%>>Maintenance</option>
		<option value="seedetail" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("seedetail")){%>selected<%}%>>SeeDetail</option>
		<option value="all" <%if(healthstatusFilterValue==null){%>selected<%}%>>All</option>
		</select> </td> 
	
    </tr>
    
    
    <tr id="search2" valign=top>
    
    <td nowrap><b>Rack ID</b></td> <td>
    <select id="selector-rackid" name="rackid" style="width:220px">
		<%				
        for (String key : rackIdList) {       			
        %>
			<option value="<%=key%>" <%if(rackidFilterValue!=null&&rackidFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>
		
		<%} %>
		<option value="all" <%if(rackidFilterValue==null){%>selected<%}%>>All</option>
		
	</select> </td>  
	 
	<td><b>&nbsp;&nbsp;&nbsp;&nbsp;SKU</b></td><td>
    <select id="selector-sku" name="sku" style="width:180px">
		<%
		HashMap biosVersionMap = new HashMap(); 
		SKUHelper helper = new SKUHelper();
		List<Entity> entities = helper.getAllSkuList();	
	    for (Entity sku : entities) {
	    	if(sku!=null && sku.get(StateConstants.BIOS_VERSIONS)!=null){
	    		try{
			    	String version = JSONObject.fromObject(sku.get(StateConstants.BIOS_VERSIONS)).get("latestversion").toString();
			    	biosVersionMap.put(sku.getName(), version);
		%>
					<option 
						value="<%=StringUtils.defaultString(sku.getName())%>" <%if(skuFilterValue!=null&&skuFilterValue.equalsIgnoreCase(sku.getName())){%>selected<%}%>><%=StringUtils.defaultString(sku.getName())%></option>
				
		<%		}catch(Exception ignore){}
	    	} 
	    }%>
		<option value="all" <%if(skuFilterValue==null){%>selected<%}%>>All</option>
		
	</select>  </td>
    
    <td><b>&nbsp;&nbsp;&nbsp;&nbsp;Reserved Resource</b></td><td>
        
        <select id="selector-reservedresource" name="reservedResource" style="width:100px">
		<%				
        for (String key : rrList) {       			
        %>
			<option value="<%=key%>" <%if(reservedResourceFilterValue!=null&&reservedResourceFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>
		
		<%} %>
		<option value="all" <%if(reservedResourceFilterValue==null){%>selected<%}%>>All</option>
		
		</select> </td>   
		<td><b>&nbsp;&nbsp;&nbsp;&nbsp;Ticketed</b></td><td>
        
        <select id="selector-ticketed" name="ticketed" style="width:100px">
		<option value="yes" <%if(ticketedFilterValue!=null&&ticketedFilterValue.equalsIgnoreCase("yes")){%>selected<%}%>>Yes</option>
		<option value="no" <%if(ticketedFilterValue!=null&&ticketedFilterValue.equalsIgnoreCase("no")){%>selected<%}%>>No</option>
		<option value="all" <%if(ticketedFilterValue==null){%>selected<%}%>>All</option>
		
		</select></td>  
		    	
    </tr>
    <tr id="search3" >
        <td  align="right" colspan="8"><input class="btn btn-primary" type="button" onclick="buildfilterContent();" value="Search"><hr/></td>
    </tr>
    </table>
        
        <form method="POST" action="/reparo/tools/executejobinbulk" onsubmit="return validateForm();">
        <input id="type" type="text" name="type" value="lomstatus" style="display:none;">
        <table>        
        <tr id="assettext1"><td colspan="8">Please provide Asset IDs as input. This tool kicks off the selected Job on all the assets entered.
        </td></tr>
        <tr id="assettext2"><td><b>Assets </b></td><td colspan="7">
            <textarea name="AssetIDs" id="assets" class="span10" rows="15" placeholder="ASSET00999999,ASSET00999998" style="width: 500px;"></textarea>
		</td></tr>
        <tr valign=top><td><b>Job</b></td><td colspan="7">
            <select id="jobname" name="job">
            <option value="-1">--select one--</option>
            <option value="registerasset">Bootstrap Asset Job</option>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="unbootstrap">UnBootstrap Asset Job</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="flipstatushv">Modify Status (Health, Admin, Asset)</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                <option value="flipmanagedby">Modify ManagedBy</option>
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
                <option value="firmwareupgrade">Firmware Upgrade TO WISB</option>
            <%}%> 
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <option value="fixnodelomrecursive">Fix Node Lom recursively</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) ||
            		"true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) ) { %>
                <option value="hwvalidate">Hardware Validation</option>
            <% } %>
            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) ||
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
                <option value="fixasset">Fix Asset</option>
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
		%>
			<br>
			<h4> Output:</h4>
			<table border=1 cellpadding=2>
			<tr><th> Asset/Fqdn </th> <th> Job ID </th></tr>
				<% for (Entity job : result.getResult()) {  %>					
					<tr><td><%=job.getName()%></td>
					<%String jobid = job.get("jobid");
						String urlPattern = "^(http:\\/\\/|https:\\/\\/)?[a-z0-9]+([\\-\\.]{1}[a-z0-9]+)*\\.[a-z]{2,5}(:[0-9]{1,5})?(\\/.*)?$";
						Boolean isUrl = jobid.matches(urlPattern);
					if(isUrl){ %>
						<td> <a href="<%=StringUtils.replace(job.get("jobid"), "|", "%7C")%>"><%=job.get("jobid")%></a></td>
					<%}else{%>
						<td><%=job.get("jobid")%></td>
					<%}%>

					<!--<%if(job.get("jobid")!=null && job.get("jobid").toLowerCase().contains("set health value to")){ %>
						<td><%=job.get("jobid")%></td>
					<%}else{%>
						<td> <a href="<%=StringUtils.replace(job.get("jobid"), "|", "%7C")%>"><%=job.get("jobid")%></a></td>
					<%}%>-->
					</tr>
				<% } %>
			</table>
			<%	} %>
		<%	} %>

<% if(it!=null && it.getFilter()!=null) {%>
	<script type='text/javascript'>
		$('#query').attr('checked', true).triggerHandler('click');	
	</script>
<%}else{%>
	<script type='text/javascript'>
		$('#query').attr('checked', true).triggerHandler('click');
	</script>
<%} %>
<script>
	$('#jobname').on('change', function () {
		if (this.value == 'flipstatushv') {
	    	$("#flipstatusconditional").show();
		} else {
	    	$("#flipstatusconditional").hide();
		}
		
		if (this.value == 'flipmanagedby') {
	    	$("#flipmanagedbyconditional").show();
		} else {
	    	$("#flipmanagedbyconditional").hide();
		}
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

</script>

<%if(it!=null && it.getFilter()!=null && result!=null){ %>
<hr>
	<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>		
	    <tr><td colspan="12">	    
	        Filter is <b>"<%=it.getFilter().replaceAll("__",":")%>"</b>.&nbsp;&nbsp;    
	    <b><%=result.getTotalNum()%></b> assets found with this filter in index.
	    </td></tr>	    
	    <tr><th><input id="checkAll" type="checkbox" onchange="swithAll();" <%if(skuFilterValue==null && rackidFilterValue==null){%>disabled<%}%>></th><th>SKU</th><th>Rack</th><th>Asset</th><th>Account</th>
	        <th>Resource</th><th>Error Type</th>
	        <th>Admin Status</th><th>Health Status</th><th>Ticketed</th></tr></thead><tbody>
	      
	    <%	    
	    	for (Entity search : result.getResult()) {
	       
	        pageContext.setAttribute("entity", search);
	    %>
	        <tr valign=top >
	        <td><input id="cb_<%=search.get(StateConstants.ASSETID)%>"  <%if(skuFilterValue==null && rackidFilterValue==null){%>disabled<%}%> value="<%=search.get(StateConstants.ASSETID)%>" type="checkbox"></td>
	        <td nowrap><%=search.get(StateConstants.SKU)%></td>
	        <td nowrap><a href="/reparo/racks/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a>
	        <td nowrap>
	        <a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.get(StateConstants.ASSETID)%></a>
	        <% if (search.contains(StateConstants.TICKET)) { %>
	            <span style="display:none">ticket</span>
	            <% pageContext.setAttribute("ticket", search.get(StateConstants.TICKET)); %>
	            <%@include file="../helpers/ticket.jsp"%>
	        <% } else { %>
	            <span style="display:none">none</span>
	        <% } %>
	        <% if (search.contains(StateConstants.FAULT)) { %>
	            <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
	        <% } %>
	        </td>
	        <td><%=search.get("account")%></td>
	        <td><%=StringUtils.defaultString(search.get("rr"))%></td>        
	        <td><%=search.get("message") + " @"+search.get("checkdate")%></td>
	        <td><%=StringUtils.defaultString(search.get(StateConstants.ADMINSTATUS))%></td>        
	        <td><%=StringUtils.defaultString(search.get(StateConstants.HEALTHSTATUS))%></td>
	        <td><%=StringUtils.defaultString("1".equals(search.get("ticketed"))?"yes":"no")%></td>
	        
	        </tr>
	    <%}%>
	</tbody></table>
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
