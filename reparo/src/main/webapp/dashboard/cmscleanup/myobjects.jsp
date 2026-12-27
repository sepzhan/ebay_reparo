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
    		<td><b><font color=red>Please note this is </font>NOT <font color=red>the regular process you should use for decomm. It's just a work around to cleanup some CMS entities when normal way fails. 
    		<br>Please try with PaaS/IaaS normal decomm progress first. You can use "delete compute" on reparo asset page if you want delete a C3 BM.
    		<br>For Pods/VMs please use Tess/C3 decomm utilities first or contact their oncall team for help.
    		<br>Please make sure </font>OS is wiped and server is unpingable <font color=red>before you use this tool for any deletion operations.</font></b></td>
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
    <thead><tr>
	<%--<% for (String field : fields.split(",")){  %>
    	<th><%=field%></th>
    <% } %> --%>
    
    <th>IP</th><th>Pingable(In 7 days)</th><th>OS Wiped</th><th>FQDN</th><th>LB</th><th>Compute</th><th>NodeServer</th><th>OsProfile</th><th>DNS</th><th>NetworkAddress</th><th>Action</th>
    
    </tr></thead><tbody>
    <% for (Entity asset : result.getResult()) {  
    	String ip = asset.get("IP");
    	if(StringUtils.isBlank(ip)){
    		continue;
    	}
    	String ipId = ip.replaceAll("\\.", "_");
    	boolean ping = new Boolean(asset.get("ping"));
    	boolean oswiped = new Boolean(asset.get("oswiped"));
    	boolean portoff = new Boolean(asset.get("portoff"));
    	String fqdn = asset.get("fqdn");
    	boolean lbExist = StringUtils.equalsIgnoreCase(asset.get("lb_exist"), "exist");
    	boolean computeExist = StringUtils.equalsIgnoreCase(asset.get("compute_exist"), "exist");
    	boolean dnsExist = StringUtils.equalsIgnoreCase(asset.get("dns_exist"), "exist");
    	boolean nodeExist = StringUtils.equalsIgnoreCase(asset.get("node_exist"), "exist");
    	boolean assetExist = StringUtils.equalsIgnoreCase(asset.get("asset_exist"), "exist");
    	boolean ospExist = StringUtils.equalsIgnoreCase(asset.get("osp_exist"), "exist");
    	boolean ipExist = StringUtils.equalsIgnoreCase(asset.get("ip_exist"), "exist");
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
		<td><%=ip%></td>
		<td><%=asset.get("ping")%></td>
		<td id="wipeOs_<%=ipId%>"><%=asset.get("oswiped")%></td>
		<td><%=fqdn%></td>
		<td id="deleteLb_<%=ipId%>"><%=asset.get("lb_exist")%>(lb)</td>
		<td id="deleteCompute_<%=ipId%>"><%=asset.get("compute_exist")%>(<%=asset.get("compute_type")%>)</td>
		<td id="deleteNodeServer_<%=ipId%>"><%=asset.get("node_exist")%>(ns)</td>
	 	<td id="deleteOsProfileInstance_<%=ipId%>"><%=asset.get("osp_exist")%>(osp)</td>
	 	<td id="deleteDns_<%=ipId%>"><%=asset.get("dns_exist")%>(dns)</td>
 		<td id="deleteNetworkAddress_<%=ipId%>"><%=asset.get("ip_exist")%>(adr)</td>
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
<% } %>
</div>

<script type="text/javascript">
	$("#table1").tablesorter({sortList: [[2,0]]});
	
	$(window).on("load",
        function() {
			refreshTotalNum();
        });
	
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
		//alert($("#action_"+ip.replaceAll('\.','_')+" option:selected").val());
		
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
		var totalnum = $('#table1 tr:visible').length-1;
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
</script>

<%@include file="../../apifooter.jsp"%>
