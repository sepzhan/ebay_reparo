<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.Calendar" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="mafschedule" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Group & Schedule Maintenance
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		pageContext.setAttribute("fqdnsReadyWithParts", MafDao.hostsReadyWithParts("C3Hypervisor"));
		pageContext.setAttribute("assetsReadyWithParts", MafDao.hostsReadyWithParts("Warmcache"));
		%>
        <div class="box-table"><div class="content-inner">
        
        <form method="POST" action="/reparo/maf/schedule"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Input Source</b></td><td>
            <select id="source" name="source">
            <option value="-1">--select source--</option>
            <option value="hostlist">List of Assets or Fqdns</option>
            <option value="rack">Rack ID</option>
            <option value="cmsquery">CMS Query</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>Maintenance Type</b></td><td>
            <select id="maintid" name="maintid" onChange="populateHosts(this);">
            <option value="-1">--select maintenance type--</option>
            <% HashMap<String, String> maintTypes = MafDao.getMaintTypesForUI();
            for (Map.Entry<String,String> entry : maintTypes.entrySet()){
    				String id = entry.getKey(); 
    				String name = entry.getValue(); %>
            		<option value="<%=id%>"><%=name%></option>
        		<% } %>
            </select>
            </td></tr>
        <tr valign=top><td><b>Compute Type</b></td><td>
            <select id="ctype" name="ctype">
            <option value="-1">--select compute type--</option>
            <option value="C3Hypervisor">C3 Hypervisor</option>
            <option value="Warmcache">WarmCache</option>
            <option value="Baremetal">Generic Baremetal</option>
            <option value="TessNode">Tess Node</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>Number Of Groups</b></td><td>
           <input id="totalgroups" type="text" name="totalgroups" placeholder="20" required>
        </td></tr>
        <tr valign=top><td><b>Interval(min)</b></td><td>
        		<select id="interval" name="interval" style="width: 50px;">
        		<%
        		int min = 10;
        		for (int i = 0; i < 12; i++) { %>
        			<option value="<%=min%>"><%=min%></option>
        		<% 
        		min += 10;
        		} %>
			</select>
        </td></tr>
        <tr valign=top><td><b>Host Count Per Group</b></td><td>
           <input id="grouphostcount" type="text" name="grouphostcount" placeholder="10" required>
        </td></tr>
        <tr valign=top><td><b>Schedule Start</b></td>
        <td>
        		<input type="radio" id="now" name="rstart" value="now"> Now <br /> 
			<input type="radio" id="time" name="rstart" value="time"> 
            Date: &nbsp;
			<select id="date" name="date" style="width: 150px;">
				<%
				Calendar c = Calendar.getInstance(); 
				SimpleDateFormat ft = new SimpleDateFormat("MMM dd, yyyy (E)");
				SimpleDateFormat sft = new SimpleDateFormat("yyyy-MM-dd");
				for (int i=0; i<14; i++) { 
				%>
					<option value="<%=sft.format(c.getTime())%>"><%=ft.format(c.getTime())%></option>
				<% 
				c.add(Calendar.DAY_OF_MONTH, 1);
				} %>
			</select> &nbsp;&nbsp; 
			Hour: &nbsp;
			<select id="hour" name="hour" style="width: 50px;">
				<option value="00">00</option>
				<option value="01">01</option>
				<option value="02">02</option>
				<option value="03">03</option>
				<option value="04">04</option>
				<option value="05">05</option>
				<option value="06">06</option>
				<option value="07">07</option>
				<option value="08">08</option>
				<option value="09">09</option>
				<option value="10">10</option>
				<option value="11">11</option>
				<option value="12">12</option>
				<option value="13">13</option>
				<option value="14">14</option>
				<option value="15">15</option>
				<option value="16">16</option>
				<option value="17">17</option>
				<option value="18">18</option>
				<option value="19">19</option>
				<option value="20">20</option>
				<option value="21">21</option>
				<option value="22">22</option>
				<option value="23">23</option>
			</select> &nbsp;&nbsp; 
			Min: &nbsp;
			<select id="min" name="min" style="width: 50px;">
				<option value="00">00</option>
				<option value="10">10</option>
				<option value="20">20</option>
				<option value="30">30</option>
				<option value="40">40</option>
				<option value="50">50</option>
			</select> &nbsp;&nbsp;
			PT (UTC - 7)
            <br/>
        </td></tr>
        </table>
        
        <div style="display:none;" id="mainttypeconditional">
        <br/><b>Command OR Git Scripts <a rel="popover"  data-content="Accepts git links that are new-line/comma separated"><i class="icon-question-sign"></i></a>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
        <textarea id="cmnd" name="cmnd" class="span10" rows="15" placeholder="https://git.vip.ebay.com/HE/Firmware_Updates/master/manufacturer/sku/scripts/BMC_upgrade.sh,https://git.vip.ebay.com/HE/Firmware_Updates/master/manufacturer/sku/scripts/BIOS_upgrade.sh" style="width: 500px;"></textarea>
  		</div>
        
        <div style="display:none;" id="rackconditional">
  		<br/><b>Rack ID &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
  		<input id="rackid" type="text" name="rackid" value="" placeholder="Enter rack id">
  		</div>
  		
  		<div style="display:none;" id="cmsconditional">
        <br/><b>CMS Query <a rel="popover"  data-content="Accepts CMS query that returns a list of Asset IDs"><i class="icon-question-sign"></i></a> &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
        <textarea id="cmsquery" name="cmsquery" class="span10" rows="15" placeholder="Rack[@resourceId=&quot;LVS:LVS03:01-0300:13:01&quot;].assets{@resourceId}" style="width: 500px;"></textarea>
        	</div>
        	
        	<div style="display:none;" id="listconditional">
        <br/><b>List of Assets or Fqdns <a rel="popover"  data-content="Accepts list of hosts that are new-line/comma separated"><i class="icon-question-sign"></i></a>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
        <textarea id="hosts" name="hosts" class="span10" rows="15" placeholder="ASSET00123123, ASSET00321321" style="width: 500px;"></textarea>
        	</div>
        
        <br/><br/>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <% if (result != null) {
			int status = it.getStatus().getStatusCode();
			if(status == 200){
		%>
				<br>
				<h4> Groups Created:</h4>
				<% if (result.getResult().size() >0)  { %>
					<table border=1 cellpadding=2 id="dTable" class="tablesorter">
					<% if(StringUtils.equals(result.getResult().get(0).getType(), "grouped_hosts")) { %>
						<thead><tr> <th>Schedule_Start</th> <th>Hosts</th> </tr></thead><tbody>
						<% for (Entity schedule : result.getResult()) {  %>
							<tr>
							<td><%=schedule.get("timestamp")%></td>
							<td><%=schedule.get("hosts")%></td>
							</tr>
						<% } %>
					<%	} else if (StringUtils.equals(result.getResult().get(0).getType(), "no_hosts")) { %>
 						 <%= result.getResult().get(0).getName() %> 
					<% } %>
					</tbody></table>
				<% } %>
		  <% } %>
	  <%	 } %>

    </div>
</div>

<script type="text/javascript">
	$('#source').on('change', function () {
		if (this.value == 'hostlist') {
		    	$("#listconditional").show();
		} else {
	    		$("#listconditional").hide();
		}
	});
	
	$('#source').on('change', function () {
		if (this.value == 'rack') {
		    $("#rackconditional").show();
		} else {
		    $("#rackconditional").hide();
		}
	});
	
	$('#source').on('change', function () {
		if (this.value == 'cmsquery') {
		    $("#cmsconditional").show();
		} else {
		    $("#cmsconditional").hide();
		}
	});
	
	$('#maintid').on('change', function () {
		if (this.value == '2' || this.value == '3' || this.value == '6' || this.value == '11') {
		    $("#mainttypeconditional").show();
		} else {
		    $("#mainttypeconditional").hide();
		}
	});
	
	//function to populate hosts based on the run_id selected
	function populateHosts(selectObj){
		var optionSelected = selectObj.options[selectObj.selectedIndex].value;
		var hosts = document.getElementById('hosts');
		<%String hostsReady = (String)pageContext.getAttribute("fqdnsReadyWithParts");%>
		<%String assetsReady = (String)pageContext.getAttribute("assetsReadyWithParts");%>
		if (optionSelected == "5"){
			hosts.value = '<%=hostsReady%>';
			return;
		} else if (optionSelected == "8"){
			hosts.value = '<%=assetsReady%>';
			return;
		} else {
			hosts.value = '';
			return;
		}
	}
	
	function validateForm() {		
		return true;
	}
</script>
<%@include file="../../apifooter.jsp"%>