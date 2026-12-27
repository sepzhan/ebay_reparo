<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.index.BuildTickets" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Bulk Create Breakfix Tickets
        </div>
        <%
        	String[] categoryList = new String[] { "CPU SKU: Count", "CPU SKU: Model", "CPU SKU: Other",
        			"CPU: CATERR/IERR", "CPU: Other", "CPU: Overtemp", "Disk SKU: Logical Count", "Disk SKU: Other",
        			"Disk SKU: Physical Count", "Disk SKU: Total Size Mismatch", "Disk: Other",
        			"Disk: Read or I/O Errors", "Disk: SMART Short Self Test Failed", "Disk: SMART Tripped",
        			"Fan: Fault", "Fan: Other", "Firmware SKU: BIOS Version", "Firmware SKU: BMC Version",
        			"Firmware SKU: Raid Controller Version", "Firmware: Chassis Version", "Firmware: Other",
        			"Logical: CMS Issue", "Logical: Imaging Failed", "Logical: Network API Issue",
        			"Logical: OS Configuration Issue", "Logical: Other", "Logical: PXE to MiniOS Failed",
        			"Logical: Reparo Issue", "Logical: SPC / DHCP Issue", "Memory SKU: Other",
        			"Memory SKU: Total Memory", "Memory: Corrected Errors Over Threshold", "Memory: Other",
        			"Memory: Uncorrected Errors", "Network: Cabling Issue", "Network: Other",
        			"Network: Subnet Mismatch", "Network: Throughput", "Network: Unreachable via IPMI",
        			"Network: Unreachable via SSH", "NIC SKU: Count", "NIC SKU: Other", "NIC SKU: Speed",
        			"NIC: Management Link Down", "NIC: Other Link Down", "NIC: Prod Link Down", "NIC: RX/TX Errors",
        			"Other SKU: Mismatch", "Other: Chassis Issue", "Other: Environmental / Temperature Issue",
        			"Other: Hardware Issue", "Other: Performance Testing Failed", "Other: Server Unstable",
        			"Other: Underperforming", "Other: User Specified", "Ping: Management Unpingable",
        			"Ping: Other Unpingable", "Ping: Prod Unpingable", "Power: Cabling Issue", "Power: Other",
        			"Power: Powered Down Unexpectedly", "Power: Won't Power Off", "Power: Won't Power On",
        			"PSU: Logicl Fault Detected", "PSU: Other", "PSU: Visual Fault Light", "Raid SKU: Controller Model",
        			"Raid SKU: Raid Level", "Raid: Configuration Issue", "Raid: Controller Battery",
        			"Raid: Failed Cache Module", "Raid: Other" };
        	String owner = StringUtils.isNotBlank((String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))
        			? (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)
        			: "Default to be ticket owner";
        	EntityResponse it = (EntityResponse) pageContext.findAttribute("it");
        	EntityResult result = (it == null ? null
        			: (it.getResult() == null || it.getResult().getResult() == null
        					|| it.getResult().getTotalNum() == 0) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        <font color="red"><b>Please note:</b></font></br>
		<font color="red"><b>Cold Breakfix:</b></font></br>		
		Server is already down or breakfix is OK to take down server for diagnostics and repair</br>
		This may cause data loss re-image or hard drive logical disk repair may happen</br>
		Admin Status in Normal or HV has VMs unmigrated are not allowed to open breakfix</br></br>
		<font color="red"><b>Live Breakfix:</b></font></br>
		Server still on traffic but hot swappable component(PSU/HDD/FAN) is requested to be hot-swapped</br>
		Server still on traffic with some part failed and want breakfix to schedule downtime with you</br>
		Server still has unmigrated VMs and you would like to open breakfix without migrating</br>
        <br/><br/>
        Please provide Asset IDs as input. This tool submits breakfix tickets on all the assets entered, unless they already have a ticket open.</br>
        <b>*You can paste in Asset IDs one per line, they don't need to be comma separated</b></br></br>       
        <form method="POST" action="/reparo/tools/createbreakfix"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Assets </b></td><td colspan="3">
            <textarea name="AssetIDs" class="span10" rows="15" placeholder="ASSET00999999,ASSET00999998" required style="width: 500px;"></textarea>
            </td></tr>
        <tr valign=top><td><b>Ticket Type</b></td>
        	<td width="100px">
	            <select onchange='changesubtypeoption();' id="type" name="type">
	            <option value="<%=BuildTickets.TYPE_BREAKFIX%>">Cold<%=BuildTickets.TYPE_BREAKFIX%></option>            
	            <option selected value="<%=BuildTickets.TYPE_LIVEBREAKFIX%>"><%=BuildTickets.TYPE_LIVEBREAKFIX%></option>                        
	            </select>
            </td>
            <td colspan="1">&nbsp;<input type="checkbox" class="custom-control-input" id="l1ticketalso" name="l1ticketalso" onchange="changel1status(this.checked);" style="display:inline-block;position:relative;bottom:3px; width:auto!important; border:1px solid #ccc" value="True">&nbsp;<b>Create L1 Also</b></td>
            <td colspan="1">&nbsp;<input type="checkbox" class="custom-control-input" id="ignorevmcheck" name="ignorevmcheck" onchange="" style="display:inline-block;position:relative;bottom:3px; width:auto!important; border:1px solid #ccc" value="True">&nbsp;<b>Ignore VM Check</b></td>
            </tr>
        <tr id="trsubtype" valign=top><td><b>Ticket Subtype</b></td><td>
            <select id="subtype" name="subtype">
            <option value="DiskHotfix">Disk hot-fix</option>
		    <option value="FanHotfix">Fan hot-fix</option>
		    <option value="LOMHotfix">LOM hot-fix</option>
		    <option selected value="PSUHotfix">PSU hot-fix</option>
		    <option value="PreserveData">Preserve data only</option>
            </select>
            </td>
            <td id="l1subtypetd"><b>&nbsp;L1 Subtype</b></td>
            <td>
            <select id="l1subtype" name="l1subtype">
            <option value="Cold-fix">Cold-fix</option>
		    <option value="Downtime scheduled">Downtime scheduled</option>
		    <option selected value="Hot-fix">Hot-fix</option>
		    <option value="Requires downtime scheduling">Requires downtime scheduling</option>
		    <option value="Reset/HardPowerCycle">Reset/HardPowerCycle</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>Ticket Category</b></td><td>
            <select id="category" name="category">
            <% for (String c : categoryList) {  %>
            	<option value="<%=c%>"><%=c%></option>
			<% } %>
		    <option selected value="Unknown">Unknown</option>
            </select>
            </td>
            <td id="l1assigneetd"><b>&nbsp;L1 Assignee&nbsp;&nbsp;</b></td>
            <td>
            <select id="l1assignee" name="l1assignee">
            	<option value="-1">auto assign</option>
            </select>
            </td></tr>
            
        <tr id="l2assigneetr" valign=top><td><b>Ticket Assignee</b></td><td>	        
	        <select id="l2assignee" name="l2assignee">
	        	<option value="-1">unassigned</option>
	        	<option value="-2">auto assign</option>
	        </select>
        </td></tr>
        <tr valign=top><td><b>Issue Detailed Description:</b></td><td colspan="3">
           <textarea id="reason" name="reason" class="span10" rows="15" placeholder="Enter the Reason(Please include all relevant logs/details that can help breakfix understand/identify your issue)" required style="width: 500px;"></textarea>
        </td></tr>
        <tr valign=top><td><b>Ticket Priority</b></td><td colspan="3">
             <select id="priority" name="priority">
             <option value="-1">--select one--</option>
             <option value="Low">Low</option>
             <option value="Standard">Standard</option>
             <option value="High">High</option>
             <option value="Urgent">Urgent</option>
             </select>
        </td></tr>
        <tr valign=top><td><b>LiveBreakfix Contact</b></td><td colspan="3">
           <input id="contact" type="text" name="contact" class="input-xlarge" placeholder="<%=owner%>" disabled>
        </td></tr>
        </table>       
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <%  if (result != null) {
			int status = it.getStatus().getStatusCode();
			if(status == 200){
		%>
			<br>
			<h4> Output:</h4>
			<table border=1 cellpadding=2>
			<tr><th> Asset </th> <th> Ticket ID </th></tr>
				<% for (Entity ticket : result.getResult()) {  %>
					<tr><td><%=ticket.getName()%></td>
					<td><%=StringUtils.isNotBlank(ticket.get("ticketnumber"))?ticket.get("ticketnumber"):ticket.get("ticketid")%></td></tr>
				<% } %>
			</table>
			<%	} %>
		<%	} %>
    </div>
</div>

<script type="text/javascript">
	$(window).on("load",
        function() {
        	var uid = '<%=owner%>';
        	var all = 'brakane,_REPARO_ADMIN,deayers,smbarker,antcampbell,chagray,sgritsevicz,dojuhola,trlu,elumactud,dnatter,tosborn,mraganit,conscott,cthang,julmer,dlepak,ramillard,dapardue,roclifford,jlaguio,stspindler,smichaelsen,tprawitt,ricarmartinez,jlaguio';
        	if(!all.includes(uid)){
        		$('#l1ticketalso').prop("disabled", true);
        		$('#ignorevmcheck').prop("disabled", true);
        		$('#l2assigneetr').hide();
        	}
        	$('#l1assignee').hide();	
    		$('#l1subtype').hide();
    		$('#l1assigneetd').hide();    		
    		$('#l1subtypetd').hide();
    		try {
    			loadL1Assignees();
    		} catch (e) {
    			console.log(e)
    		}
    		
        }
    );


	function loadL1Assignees() {
		$.ajax({
			url : '/reparo/lcmstatus/l1autoticketassignees',
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							// console.log(data.result)
							for (var i = 0; i < result.length; i++) {
								// console.log(result[i]);
								var user_id = result[i]['user_id'];
								var func = result[i]['function'];
								if ("L1" == func ){
									$("#l1assignee").append(new Option(user_id, user_id));
								}else if ("L2" == func ){
									$("#l2assignee").append(new Option(user_id, user_id));
								}else if ("Hybrid" == func ){
									$("#l1assignee").append(new Option(user_id, user_id));
									$("#l2assignee").append(new Option(user_id, user_id));
								}else if ("FTE" == func ){
									$("#l1assignee").append(new Option(user_id, user_id));
									$("#l2assignee").append(new Option(user_id, user_id));
								}
							}
						} else {
							// console.log(status)
						}
					} catch (e) {
						console.log(e)
					}
				},
			error : function(err) {
				console.log(err)
			}
		});
	}
    
	function validateForm() {
		if($('#assets').val() == '') {
			alert('Please enter one or more assets');
			return false;
		}		
		return true;
	}
	
	function changel1status(value){
		//alert(value);
		if(value == false) {
			$('#l1assignee').hide();	
			$('#l1subtype').hide();
			$('#l1assigneetd').hide();	
			$('#l1subtypetd').hide();
			
		}else{
			$('#l1assignee').show();	
			$('#l1subtype').show();
			$('#l1assigneetd').show();	
			$('#l1subtypetd').show();
		} 		
		return true;    	
    	
    }
	
	function changesubtypeoption() {
		if($('#type').val() == '<%=BuildTickets.TYPE_BREAKFIX%>') {
			$('#subtype')
		    .find('option')
		    .remove()
		    .end()
		    //.append('<option value="-1">--select one--</option>')
		    //.append('<option value="Provision">Provisioning</option>')
		    //.append('<option value="PostProvision">Post-provisioning</option>')
		    //.append('<option value="WarmCache">Warm cache</option>')
		    .append('<option value="Validation">Validation</option>')
		    //.append('<option value="Performance">Performance</option>')
		    .val('Validation');
			//$('#trsubtype').hide();
			//$('#subtype').prop("disabled", true);
			$('#contact').prop("disabled", true);
			$('#l1subtype').val('Cold-fix');
			
		}else if($('#type').val() == '<%=BuildTickets.TYPE_LIVEBREAKFIX%>') {
			$('#subtype')
		    .find('option')
		    .remove()
		    .end()
		    .append('<option value="DiskHotfix">Disk hot-fix</option>')
		    .append('<option value="FanHotfix">Fan hot-fix</option>')
		    .append('<option value="LOMHotfix">LOM hot-fix</option>')
		    .append('<option value="PSUHotfix">PSU hot-fix</option>')
		    .append('<option value="PreserveData">Preserve data only</option>')
		    .val('PreserveData');	
			$('#trsubtype').show();	
			$('#subtype').prop("disabled", false);
			$('#contact').prop("disabled", false);
			$('#l1subtype').val('Hot-fix');
		} 		
		return true;
	}
</script>
<%@include file="../../apifooter.jsp"%>
