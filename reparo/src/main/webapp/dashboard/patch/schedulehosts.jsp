<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="schedulehosts" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Schedule generic hosts for patching
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		pageContext.setAttribute("hostMap", PatchingDao.getProfileHostsMapping());
		pageContext.setAttribute("hostMap1", PatchingDao.getCompliantProfileHostsMapping());
		pageContext.setAttribute("hostMap2", new HashMap<String,String>());
		%>
        <div class="box-table"><div class="content-inner">
        
        <form method="POST" action="/reparo/patch/schedulehosts"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Profile</b></td><td>
        		<select id="profile" name="profile" onChange="populateHosts(this);">
        		<option value="-1">--select profile id--</option>
        		<% List<Entity> profileList = PatchingDao.getGenericProfiles();
        		for (Entity er: profileList) { %>
            		<option value="<%=er.get("profileid")%>"><%=er.get("profileid")%></option>
        		<% } %>
        		</select>	
        	</td></tr>
        
        <tr valign=top><td><a id="link" onclick="toggleTable();">View Hosts</a></td><td>
           <table border=1 cellpadding=2 cellspacing=2 id="mapTable" style="display:none;">
  	          	<tr><td>All</td><td>
  	          	<textarea id="allhosts" name="allhosts" rows="6" cols="50" placeholder="lvs1b02c-bq21.stratus.phx.ebay.com,chd9b02c-bb21.stratus.phx.ebay.com" style="width: 500px;" disabled></textarea>
  	          	</td></tr>
  	          	<tr><td>Compliant</td><td>
  	          	<textarea id="hosts1" name="hosts1" rows="6" cols="50" placeholder="lvs1b02c-bq21.stratus.phx.ebay.com,chd9b02c-bb21.stratus.phx.ebay.com" style="width: 500px;" disabled></textarea>
  	          	</td></tr>
  	          	<tr><td>Non-Compliant</td><td>
  	          	<textarea id="hosts2" name="hosts2" rows="6" cols="50" placeholder="lvs1b02c-bq21.stratus.phx.ebay.com,chd9b02c-bb21.stratus.phx.ebay.com" style="width: 500px;" disabled></textarea>
  	          	</td></tr>
        		</table>	
        </td></tr>
        
        <tr valign=top><td><b>Hosts(optional)</b> <a rel="popover" data-content="Patch the specified hosts only. If not specified, all the non-compliant hosts from the selected profile will be patched"><i class="icon-question-sign"></i></a></td><td>
           <input id="hosts" type="text" name="hosts" class="input-xlarge" placeholder="lvs1b02c-bq21.stratus.phx.ebay.com,chd9b02c-bb21.stratus.phx.ebay.com">
        </td></tr>
        <tr valign=top><td><b>Patching Options</b></td><td>
            <input type="radio" id="patch1" name="patchoption" value="bg-upgrade"> Upgrade
            <br/>
            <input type="radio" id="patch2" name="patchoption" value="rollback"> Rollback
            <br/>
            <input type="radio" id="patch3" name="patchoption" value="bg-upgrade live-patch" disabled> Live Kernel Patch (no reboot)
            <br/><br/>
        </td></tr>
        
        <tr valign=top><td><b>Reboot Required</b></td><td>
            <input type="radio" id="reboot1" name="reboot" value="true"> Yes
            <br/>
            <input type="radio" id="reboot2" name="reboot" value="false"> No
            <br/><br/>
        </td></tr>
        
        <tr valign=top><td><b>Host Count Per Group</b></td><td>
           <input id="grouphostcount" type="text" name="grouphostcount" class="input-xlarge" placeholder="10" required>
        </td></tr>
        <tr valign=top><td><b>Number Of Groups</b></td><td>
           <input id="totalgroups" type="text" name="totalgroups" class="input-xlarge" placeholder="20">
        </td></tr>
        <tr valign=top><td><b>Interval(min)</b></td><td>
           <input id="interval" type="text" name="interval" class="input-xlarge" value="5" required>
        </td></tr>
        <tr valign=top><td><b>Schedule Start</b></td><td>
            <input type="radio" id="now" name="rstart" value="now"> Now
            <br/>
            <input type="radio" id="time" name="rstart" value="time"> Specify time
            <br/><br/>
        </td></tr>
        </table>
        
        <div style="display:none;" id="conditional">
  		</br><b>Timestamp &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
  		<input id="start" type="text" name="start" value="" placeholder="yyyy-mm-dd hh:mm:ss">
  		</div>
        
        <input type="checkbox" name="forcepatch" value="true"> <b>Force Patch</b> <a rel="popover" data-content="Patch the hosts regardless of EBOSS compliance"><i class="icon-question-sign"></i></a>
        <br/><br/>
        <input type="checkbox" name="updatedb" value="true"> <b>Update DB</b>
        <br/><br/>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <% if (result != null) {
			int status = it.getStatus().getStatusCode();
			Entity metaData = result.getMetadata();
			if(status == 200){
		%>
				<br>
				<h4> Job_id: <%=metaData.get("job_id")%></h4> 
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

	//function to populate hosts based on the run_id selected
	function populateHosts(selectObj){
		var optionSelected = selectObj.options[selectObj.selectedIndex].value;
		var allhosts = document.getElementById('allhosts');
		var hosts1 = document.getElementById('hosts1');
		var hosts2 = document.getElementById('hosts2');
		if (optionSelected == "-1"){
			allhosts.value = '';
			hosts1.value = '';
			hosts2.value = '';
			return;
		}
		<%HashMap<String, String> hostmap = (HashMap<String,String>)pageContext.getAttribute("hostMap");
		HashMap<String, String> hostmap1 = (HashMap<String,String>)pageContext.getAttribute("hostMap1");
		HashMap<String, String> hostmap2 = (HashMap<String,String>)pageContext.getAttribute("hostMap2");
		for (Map.Entry<String,String> entry : hostmap.entrySet()){
			String runid = entry.getKey(); %>
			if (optionSelected == "<%=runid%>"){
				<%String hostlist = hostmap.get(runid); %>
				allhosts.value = '<%=hostlist%>';
				<%String hostlist1 = hostmap1.get(runid); %>
				hosts1.value = '<%=hostlist1%>';
				<%String hostlist2 = hostmap2.get(runid); %>
				hosts2.value = '<%=hostlist2%>';
		    }
	    <% } %>
	}
	
	function toggleTable() {
	    var mTable = document.getElementById("mapTable");
	    mTable.style.display = (mTable.style.display == "table") ? "none" : "table";
	}
	
	var conditionalContent = $('#conditional'),
	group = $('input[type=radio][name=rstart]');
	group.change(function() {
		conditionalContent.toggle(group.filter(':checked').val() === 'time');
	}).change();
	
</script>

<%@include file="../../apifooter.jsp"%>
