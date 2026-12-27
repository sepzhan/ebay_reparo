<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="group" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Group C3 Hypervisors and schedule for patching
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>
        <div class="box-table"><div class="content-inner">
        
        <form method="POST" action="/reparo/patch/group"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Input Source</b></td><td>
            <select id="source" name="source">
            <option value="cms">CMS</option>
            <option value="hosts">List of fqdns</option>
            </select>
            </td></tr>            
        <tr valign=top><td><b>AZ</b></td><td>
            <select id="az" name="az">
            <option value="LVS01">LVS01</option>
            <option value="LVS02">LVS02</option>
            <option value="PHX01">PHX01</option>
            <option value="PHX02">PHX02</option>
            <option value="SLC01">SLC01</option>
            <option value="SLC07">SLC07</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>VPC</b></td><td>
            <select id="vpc" name="vpc">
            <option value="dev">dev</option>
            <option value="mpt-prod">mpt-prod</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>Run</b></td><td>
            <select id="run" name="run">
            <option value="22">Patching lvs01 dev HVs</option>
            <option value="10">Patching lvs02 dev HVs</option>
            <option value="16">Patching phx01 dev HVs</option>
            <option value="7">Patching phx02 dev HVs</option>
            <option value="19">Patching slc01 dev HVs</option>
            <option value="4">Patching slc07 dev HVs</option>
            <option value="28">Patching lvs01 mpt-prod HVs</option>
            <option value="34">Patching lvs02 mpt-prod HVs</option>
            <option value="25">Patching phx01 mpt-prod HVs</option>
            <option value="37">Patching phx02 mpt-prod HVs</option>
            <option value="31">Patching slc01 mpt-prod HVs</option>
            <option value="40">Patching slc07 mpt-prod HVs</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>Host Count Per Group</b></td><td>
           <input id="grouphostcount" type="text" name="grouphostcount" class="input-xlarge" placeholder="10" required>
        </td></tr>
        <tr valign=top><td><b>Number Of Groups</b></td><td>
           <input id="totalgroups" type="text" name="totalgroups" class="input-xlarge" placeholder="20" required>
        </td></tr>
        <tr valign=top><td><b>Schedule Start</b></td><td>
           <input id="start" type="text" name="start" class="input-xlarge" placeholder="yyyy-mm-dd hh:mm:ss" required>
        </td></tr>
        </table>
        
        <div style="display:none;" id="sourceconditional">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Hosts </b></td><td>
            <textarea name="hosts" class="span10" rows="15" placeholder="lvs1b02c-bq21.stratus.phx.ebay.com,chd9b02c-bb21.stratus.phx.ebay.com" style="width: 500px;"></textarea>
            </td></tr>
            </table>
        </div>
        
        <input type="checkbox" name="updatedb" value="true"> <b>Update DB</b>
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
		if (this.value == 'hosts') {
	    		$("#sourceconditional").show();
		} else {
	    		$("#sourceconditional").hide();
		}
	});
	
	function validateForm() {
		if($('#start').val() == '') {
			alert('Please enter the schedule_start datetime.');
			return false;
		}		
		return true;
	}
</script>
<%@include file="../../apifooter.jsp"%>
