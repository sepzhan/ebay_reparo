<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="myobjects" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
if (result == null) {
%>
    <b>No objects found.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String fields = metaData.get("fields");
    String total = metaData.get("total");
    %>
    <table class="table table-condensed table-nonfluid">
    <tbody>
    <tr>
    		<td style="text-align:center" nowrap><b>Total Objects</b><br/><div id="totalnum" class="btn btn-success btn-small"><h4><%=metaData.get("total")%></h4></div><td width=50></td></td>
    		<td><b><font color=red>
    		For Pods/VMs please use Tess/C3 decomm utilities first or contact their oncall team for help.
    		</font></b></td>
    </tr>
    </tbody></table>
    
    Filter:&nbsp;<select id="filterselect" name="filterselect" style="width:170px; margin-top: 5px;" onchange="filterAction(this.value)">
	    <option value="p">Pingable</option>
	    <option value="u">Unpingable</option>
	    <option value="b">LB Exists</option>
	    <option value="c">Compute Exists</option>
		<option value="n">NodeServer Exists</option>
		<option value="o">OsProfile Exists</option>
		<option value="d">DNS Exists</option>
		<option value="i">NetworkAddress Exists</option>
		<option value="g">All Done</option>
		<option value="" selected>All Pending</option>
	</select> 
    
    <table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
    <thead>
    <tr>
    <th colspan="7" style="text-align:center;background:#EFEFEF">ASSET INFORMATION</th>
    <th colspan="3" style="text-align:center;background:#EFEFEF">ASSET RECORDS</th>
    <th colspan="4" style="text-align:center;background:#EFEFEF">CMS RECORDS</th>
    <th colspan="2" style="text-align:center;background:#EFEFEF">ACTIONS</th>
    </tr>
    <tr>
    <th><input id="checkAll" type="checkbox" onchange="switchAll();"></th>
    <th>IP</th><th>Asset</th><th>Rack</th><th>FQDN</th><th>Pingable(In 7d)</th><th>Added Date</th><th>OS Wiped</th><th>DNS</th><th>LB</th><th>Compute</th><th>NodeServer</th><th>OsProfile</th><th>NetworkAddress</th><th>Reparo Job</th><th>Clean Records</th>
    </tr></thead><tbody>
    <% 
    int count = 0;
    for (Entity asset : result.getResult()) {  
    	count++;
    	String ip = asset.get("IP");
    	if(StringUtils.isBlank(ip)){
    		continue;
    	}
    	String ipId = ip.replaceAll("\\.", "_");
    	boolean ping = new Boolean(asset.get("ping"));
    	boolean oswiped = new Boolean(asset.get("oswiped"));
    	boolean portoff = new Boolean(asset.get("portoff"));
    	String fqdn = asset.get("fqdn");
    	String assetid = asset.get("assetid");
    	String rackid = asset.get("rackid");
    	String date = asset.get("date").substring(0,10);
    	boolean lbExist = StringUtils.equalsIgnoreCase(asset.get("lb_exist"), "exist");
    	boolean computeExist = StringUtils.equalsIgnoreCase(asset.get("compute_exist"), "exist");
    	boolean dnsExist = StringUtils.equalsIgnoreCase(asset.get("dns_exist"), "exist");
    	boolean nodeExist = StringUtils.equalsIgnoreCase(asset.get("node_exist"), "exist");
    	boolean assetExist = StringUtils.equalsIgnoreCase(asset.get("asset_exist"), "exist");
    	boolean ospExist = StringUtils.equalsIgnoreCase(asset.get("osp_exist"), "exist");
    	boolean ipExist = StringUtils.equalsIgnoreCase(asset.get("ip_exist"), "exist");
    	String jobid = asset.get("latest_job");
		String label = "";
		if(ping){
			label+="p";
		}else{
			label+="u";
		}
		if(lbExist){
			label+="b";
		}
		if(dnsExist){
			label+="d";
		}
		if(computeExist){
			label+="c";
		}
		if(nodeExist){
			label+="n";
		}
		if(assetExist){
			label+="a";
		}
		if(ospExist){
			label+="o";
		}
		if(ipExist){
			label+="i";
		}
		if(!lbExist && !dnsExist && !computeExist && !nodeExist && !ospExist && !ipExist){
			label+="g";
		}		
	%>

		<tr id="tr_<%=ipId%>" data-label="<%=label%>" <%if(!lbExist && !dnsExist && !computeExist && !nodeExist && !ospExist && !ipExist){%>style="display:none;"<%}%>>
		<td><input id="cb_<%=ip%>" value="<%=ip%>" type="checkbox"></td>
		<td><%=ip%></td>
		<td><a href="/reparo/assets/<%=ServletUtils.urlEncode(rackid)%>/<%=ServletUtils.urlEncode(assetid)%>"><%=assetid%></a></td>
		<td><%=rackid%></td>
		<td><%=fqdn%></td>
		<td>
			<% if (ping) { %>
				yes
			<% } else { %>
				no
			<% } %>
		</td>
		<td><%=date%></td>
		<td id="wipeOs_<%=ipId%>">
			<% if (oswiped) { %>
				yes
			<% } else { %>
				no
			<% } %>
		</td>
		<td id="deleteDns_<%=ipId%>">
		 	<% if (dnsExist) { %>
				&#10004;
			<% } else { %>
				&#10008;
			<% } %>
	 	</td>
		<td id="deleteLb_<%=ipId%>">
			<% if (lbExist) { %>
				&#10004;
			<% } else { %>
				&#10008;
			<% } %>
		</td>
		<td id="deleteCompute_<%=ipId%>">
			<% if (computeExist) { %>
				&#10004; (<%=asset.get("compute_type")%>)
			<% } else { %>
				&#10008;
			<% } %>
		</td>
		<td id="deleteNodeServer_<%=ipId%>">
			<% if (nodeExist) { %>
				&#10004;
			<% } else { %>
				&#10008;
			<% } %>
		</td>
	 	<td id="deleteOsProfileInstance_<%=ipId%>">
		 	<% if (ospExist) { %>
				&#10004;
			<% } else { %>
				&#10008;
			<% } %>
	 	</td>
 		<td id="deleteNetworkAddress_<%=ipId%>">
	 		<% if (ipExist) { %>
				&#10004;
			<% } else { %>
				&#10008;
			<% } %>
 		</td>
 		<td>
		<% if(StringUtils.equalsIgnoreCase(jobid, "n/a")) { %>
			<%=jobid%>
		<% } else { %>
			<a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(jobid)%>">view job</a>
		<% } %>
		</td>
		<td>
		<select id="action_<%=ipId%>" name="action" style="width:170px; margin-top: -2px;" onchange="submitAction('<%=asset.get("IP")%>', '<%=asset.get("fqdn")%>', this.value)">
			<option value="select" selected>--Select--</option>
			<option value="poweroff" <%if(!ping){%>disabled<%}%>>Turn Off</option>
			<option value="wipeOs" <%if(ping||oswiped){%>disabled<%}%>>Wipe OS</option>
			<option value="deleteLb" <%if(ping || !lbExist){%>disabled<%}%>>Delete LB</option>
			<option value="deleteCompute" <%if(ping || lbExist || !computeExist){%>disabled<%}%>>Delete Compute</option>
			<option value="deleteNodeServer" <%if(ping || lbExist || computeExist || !nodeExist){%>disabled<%}%>>Delete NodeServer</option>
			<option value="deleteOsProfileInstance" <%if(ping || lbExist || computeExist || nodeExist || !ospExist){%>disabled<%}%>>Delete OsProfileInstance</option>
			<option value="deleteDns" <%if(ping || lbExist || computeExist || nodeExist || ospExist || !dnsExist){%>disabled<%}%>>Delete DNS</option>
			<option value="deleteNetworkAddress" <%if(ping || lbExist || computeExist || nodeExist || ospExist || dnsExist || !ipExist){%>disabled<%}%>>Delete NetworkAddress</option>
			<option value="deleteAll" <%if(ping || (!lbExist && !dnsExist && !computeExist && !nodeExist && !ospExist && !ipExist)){%>disabled<%}%>>Delete All</option>
			<option value="porton" <%if(ping||!portoff){%>disabled<%}%>>TurnOnEthPort</option>
			<option value="restoreAll"<%if(ping){%>disabled<%}%>>RollbackCMS</option>
		</select><div id="select_<%=ipId%>" style="display:none"><font color="red">Executing...</font></div> 
		</td>
		</tr>
	<% } %>
	</tbody></table>
	
	<br/><br/>
	<button style="font-size : 15px;" onclick="kickoff();">Clean Everything</button> <a rel="popover" data-content="Cleanup job will power off and exit if the asset is pingable. If the asset is down for a week, the job will wipe the disk and cleanup asset and CMS records."><i class="icon-info-sign"></i></a>

	<br/><br/><br/>
	<table style="display:none" id="jobTable" class="tablesorter table table-bordered table-striped table-condensed">
		<tr><th width="15%">IP</th><th width="85%">Cleanup Job</th></tr>		    
	</table>
<% } %>
</div>

<script type="text/javascript">
	
	$(window).on("load",
        function() {
			refreshTotalNum();
        });
	
	function switchAll() { 	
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
	
	function kickoff() {		
		var tab = document.getElementById('table1'); // id of table
		var text = '';
		var count = 0;
		for(j = 0 ; j < tab.rows.length ; j++) 
		{     
			if(tab.rows[j].cells[0].firstChild.checked){
				if(text!=''){
					text = text+','+tab.rows[j].cells[0].firstChild.value;
				}else{
					text = tab.rows[j].cells[0].firstChild.value;
				}
				count++;
			}
		}
		if(text==''){
			alert('Please select some IPs to kickoff');
		}
		$.ajax({
			type:"POST",
			url :"/reparo/cmscleanup/bulkcleanup?output=json",
			data: JSON.stringify({'ips':text}),
			contentType: 'application/json',
			beforeSend:function(){
			},
			success:function(data){
				if(data.status.statusCode == 200) {
					var entityList = data.result.result;
					var arrayLength = entityList.length;
					for (var i = 0; i < arrayLength; i++) {
						var table = document.getElementById('jobTable');
						var row = table.insertRow(1);
						var cell1 = row.insertCell(0);
						var cell2 = row.insertCell(1);
						cell1.innerHTML = entityList[i]['_name'];
						cell2.innerHTML = entityList[i]['jobid'];
					}
					if(document.getElementById("jobTable").rows.length>1){
						document.getElementById("jobTable").style.display = "";
					}else{
						document.getElementById("jobTable").style.display = "none";
					}
				}else{
					alert('Cleanup job kickoff failed');              	
				}	        	  	        	  
			},
			complete: function(XMLHttpRequest, textStatus){
			},
			error: function(){
			}
		});
	}
	
	function submitAction(ip, fqdn, action) {
		if(action=='poweroff' || action=='wipeOs'){
			if($("#deleteCompute_"+ip.replaceAll('\.','_')).html().includes("(bm)")){
				if(confirm("Are you sure to do '"+action+"' on this entity " + ip +"?\nIt could take few miniutes to return.")){
					$("#action_"+ip.replaceAll('\.','_')).val("select").hide();
					$("#select_"+ip.replaceAll('\.','_')).show();
					cmsCleanupAction(ip, fqdn, action);
				}else{
					$("#action_"+ip.replaceAll('\.','_')).val("select");
				}
			}else{
				alert("This action is not supported on type of pod/vm, please contact owner to do it manually before executing any other steps. " + ip);
				$("#action_"+ip.replaceAll('\.','_')).val("select");
			}
			
		}else{
			if(confirm("Are you sure to do '"+action+"' on this entity " + ip +"?\nIt could take few miniutes to return.")){
				$("#action_"+ip.replaceAll('\.','_')).val("select").hide();
				$("#select_"+ip.replaceAll('\.','_')).show();
				cmsCleanupAction(ip, fqdn, action);
			}else{
				$("#action_"+ip.replaceAll('\.','_')).val("select");
			}
		}		
	} 
	
	function filterAction(value) {
		$('#table1 > tbody  > tr').each(function(index, tr) {
			var label = tr.getAttribute("data-label");
			if(value=='g'){
				if(label.includes(value)){
					$('#table1 tbody tr:eq('+index+')').show();
				}else{
					$('#table1 tbody tr:eq('+index+')').hide();
				};
			}else{
				if(label.includes(value) && !label.includes('g')){
					$('#table1 tbody tr:eq('+index+')').show();
				}else{
					$('#table1 tbody tr:eq('+index+')').hide();
				};
			}
		});
		refreshTotalNum();
	} 
	
	function refreshTotalNum() {
		var totalnum = $('#table1 tr:visible').length-2;
		$("#totalnum").html("<h4>"+totalnum+"</h4>");
		
	} 
	
	function cmsCleanupAction(ip, fqdn, action){
		$.ajax({
            type:"POST",
            url :"/reparo/cmscleanup/action",
            data: JSON.stringify({'ip':ip, 'fqdn':fqdn, 'action':action}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
            		if(action=='poweroff'){
            			alert(action+" triggered on "+ip+", need wait at least 3 days to keep it unpingable before executing following steps");
            		}else{
	            		alert(action+" execution succeeded on "+ip);
	            	}
            	
	            	if(action=='wipeOs'){
	        			$("#action_"+ip.replaceAll('\.','_') +" option[value=wipeOs]").prop('disabled', true);
	        		}
	            	
	            	if(action=='porton'){
	        			$("#action_"+ip.replaceAll('\.','_') +" option[value=porton]").prop('disabled', true);
	        		}
	            	
            		if(action=='deleteLb'){
            			$("#"+action+"_"+ip.replaceAll('\.','_')).html("none(lb)");
            			var lab = $("#tr_"+ip.replaceAll('\.','_')).attr("data-label");
            			$("#tr_"+ip.replaceAll('\.','_')).attr("data-label",lab.replaceAll('b',''));
            		}else if(action=='deleteCompute'){
            			$("#"+action+"_"+ip.replaceAll('\.','_')).html("none(n/a)");
            			var lab = $("#tr_"+ip.replaceAll('\.','_')).attr("data-label");
            			$("#tr_"+ip.replaceAll('\.','_')).attr("data-label",lab.replaceAll('c',''));
            		}else if(action=='deleteNodeServer'){
            			$("#"+action+"_"+ip.replaceAll('\.','_')).html("none(ns)");
            			var lab = $("#tr_"+ip.replaceAll('\.','_')).attr("data-label");
            			$("#tr_"+ip.replaceAll('\.','_')).attr("data-label",lab.replaceAll('n',''));
            		}else if(action=='deleteOsProfileInstance'){
            			$("#"+action+"_"+ip.replaceAll('\.','_')).html("none(osp)");
            			var lab = $("#tr_"+ip.replaceAll('\.','_')).attr("data-label");
            			$("#tr_"+ip.replaceAll('\.','_')).attr("data-label",lab.replaceAll('o',''));
            		}else if(action=='deleteDns'){
            			$("#"+action+"_"+ip.replaceAll('\.','_')).html("none(dns)");
            			var lab = $("#tr_"+ip.replaceAll('\.','_')).attr("data-label");
            			$("#tr_"+ip.replaceAll('\.','_')).attr("data-label",lab.replaceAll('d',''));
            		}else if(action=='deleteNetworkAddress'){
            			$("#"+action+"_"+ip.replaceAll('\.','_')).html("none(adr)");
            			var lab = $("#tr_"+ip.replaceAll('\.','_')).attr("data-label");
            			$("#tr_"+ip.replaceAll('\.','_')).attr("data-label",lab.replaceAll('i',''));
            		}else if(action=='wipeOs'){
            			$("#"+action+"_"+ip.replaceAll('\.','_')).html("true");
            		}
            		
            		
            		if(action=='deleteLb' && $("#deleteCompute_"+ip.replaceAll('\.','_')).html().startsWith("exist")){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteLb]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteCompute]").prop('disabled', false);
            		}else if(action=='deleteLb' && $("#deleteNodeServer_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteLb]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNodeServer]").prop('disabled', false);
            		}else if(action=='deleteLb' && $("#deleteOsProfileInstance_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteLb]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteOsProfileInstance]").prop('disabled', false);
            		}else if(action=='deleteLb' && $("#deleteDns_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteLb]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteDns]").prop('disabled', false);
            		}else if(action=='deleteLb' && $("#deleteNetworkAddress_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteLb]").prop('disabled', true);
            			if($("#wipeOs_"+ip.replaceAll('\.','_')).html().startsWith('true')){
            				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNetworkAddress]").prop('disabled', false);
            			}
            		}
            		
            		
            		if(action=='deleteCompute' && $("#deleteNodeServer_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteCompute]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNodeServer]").prop('disabled', false);
            		}else if(action=='deleteCompute' && $("#deleteOsProfileInstance_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteCompute]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteOsProfileInstance]").prop('disabled', false);
            		}else if(action=='deleteCompute' && $("#deleteDns_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteCompute]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteDns]").prop('disabled', false);
            		}else if(action=='deleteCompute' && $("#deleteNetworkAddress_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteCompute]").prop('disabled', true);
            			if($("#wipeOs_"+ip.replaceAll('\.','_')).html().startsWith('true')){
            				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNetworkAddress]").prop('disabled', false);
            			}
            		}
            		
            		if(action=='deleteNodeServer' && $("#deleteOsProfileInstance_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNodeServer]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteOsProfileInstance]").prop('disabled', false);
            		}else if(action=='deleteNodeServer' && $("#deleteDns_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNodeServer]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteDns]").prop('disabled', false);
            		}else if(action=='deleteNodeServer' && $("#deleteNetworkAddress_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNodeServer]").prop('disabled', true);
            			if($("#wipeOs_"+ip.replaceAll('\.','_')).html().startsWith('true')){
            				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNetworkAddress]").prop('disabled', false);
            			}
            		}
            		
            		if(action=='deleteOsProfileInstance' && $("#deleteDns_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteOsProfileInstance]").prop('disabled', true);
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteDns]").prop('disabled', false);
            		}else if(action=='deleteOsProfileInstance' && $("#deleteNetworkAddress_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteOsProfileInstance]").prop('disabled', true);
            			if($("#wipeOs_"+ip.replaceAll('\.','_')).html().startsWith('true')){
            				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNetworkAddress]").prop('disabled', false);
            			}
            		}
            		
            		if(action=='deleteDns' && $("#deleteNetworkAddress_"+ip.replaceAll('\.','_')).html().startsWith('exist')){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteDns]").prop('disabled', true);
            			if(data.filter=='networkaddress_no_exist'){
            				$("#deleteNetworkAddress_"+ip.replaceAll('\.','_')).html("none");
            			}else{
            				if($("#wipeOs_"+ip.replaceAll('\.','_')).html().startsWith('true')){
            					$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNetworkAddress]").prop('disabled', false);
            				}
            			}
            		}
            		
            		if(action=='deleteNetworkAddress'){
            			$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNetworkAddress]").prop('disabled', true);
            		}
            		
                }else{
                	alert('execute cms cleanup action "'+action+'" failed on ip: '+ip+'. '+data.status.message);              	
                } 
            	if(action=='deleteAll'){
        			if(data.filter.includes('lb,')){
        				$("#deleteLb_"+ip.replaceAll('\.','_')).html("none(lb)");
        				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteLb]").prop('disabled', true);
        			}
        			if(data.filter.includes('compute,')){
        				$("#deleteCompute_"+ip.replaceAll('\.','_')).html("none(n/a)");
        				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteCompute]").prop('disabled', true);
        			}
        			if(data.filter.includes('nodeserver,')){
        				$("#deleteNodeServer_"+ip.replaceAll('\.','_')).html("none(ns)");
        				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNodeServer]").prop('disabled', true);
        			}
        			if(data.filter.includes('osprofileinstance,')){
        				$("#deleteOsProfileInstance_"+ip.replaceAll('\.','_')).html("none(osp)");
        				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteOsProfileInstance]").prop('disabled', true);
        			}
        			if(data.filter.includes('dns,')){
        				$("#deleteDns_"+ip.replaceAll('\.','_')).html("none(dns)");
        				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteDns]").prop('disabled', true);
        			}
        			if(data.filter.includes('networkaddress,')){
        				$("#deleteNetworkAddress_"+ip.replaceAll('\.','_')).html("none(adr)");
        				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteNetworkAddress]").prop('disabled', true);
        			}
        			if(data.status.statusCode == 200) {
        				$("#action_"+ip.replaceAll('\.','_') +" option[value=deleteAll]").prop('disabled', true);
        				$("#tr_"+ip.replaceAll('\.','_')).attr("data-label","g");
        				$("#tr_"+ip.replaceAll('\.','_')).hide();
        			}
        		}
            	$("#action_"+ip.replaceAll('\.','_')).val("select").show();
            	$("#select_"+ip.replaceAll('\.','_')).hide();
            	refreshTotalNum();
            },
            complete: function(XMLHttpRequest, textStatus){
            	$("#action_"+ip.replaceAll('\.','_')).val("select").show();
            	$("#select_"+ip.replaceAll('\.','_')).hide();
            },
            error: function(){
            	$("#action_"+ip.replaceAll('\.','_')).val("select").show();
            	$("#select_"+ip.replaceAll('\.','_')).hide();
            	alert('execute cms cleanup action "'+action+'" failed on ip: '+ip);  
            }
         });	    	
	}
	
	$("#table1").tablesorter({
		sortList: [[6,1]],
		headers: {0: {sorter: false}, 1: {sorter: false}, 2: {sorter: false}, 3: {sorter: false}, 4: {sorter: false}, 18: {sorter: false},19: {sorter: false}}
	});
</script>

<%@include file="../../apifooter.jsp"%>
