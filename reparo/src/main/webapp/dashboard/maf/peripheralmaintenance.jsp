<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil"%>
<%@page import="com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao"%>
<%@page import="java.util.Calendar" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="peripheralmaintenance" />
</jsp:include>
<div class="resultdata">
	<div class="span11" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-wrench"></i> Schedule Peripheral Maintenance
		</div>
		<%
        EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>
		<div class="box-table">
			<div class="content-inner">

				<form method="POST" action="/reparo/maf/peripheralmaintenance"
					onsubmit="return validateForm()">

					<b>Input Source &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b> 
					<select id="source" name="source">
						<option value="-1">--select source--</option>
						<option value="rack">Rack ID</option>
						<option value="parenttag">Parent Tag</option>
						<option value="switch">Switch</option>
						<option value="asset">Asset ID</option>
					</select> <br />

					<div style="display: none;" id="rackconditional">
						<b>Rack ID &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b> 
						<input id="rackid" type="text" name="rackid" value="" placeholder="SLC:SLC02:01-179:01:23">
					</div>

					<div style="display: none;" id="parenttagconditional">
						<b>Parent Tag &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
						<input id="ptag" type="text" name="ptag" value="" placeholder="Enter the parentTag of Assets">
					</div>
					
					<div style="display: none;" id="switchconditional">
						<b>Switch &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
						<input id="fswitch" type="text" name="fswitch" value="" placeholder="Enter the switch label">
					</div>
					
					<div style="display: none;" id="assetconditional">
						<b>Asset ID &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
						<input id="fasset" type="text" name="fasset" value="" placeholder="ASSET12345678">
					</div>

					<table border=0 cellpadding=2 cellspacing=2>
						<tr valign=top>
							<td><b>Actions&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b></td>
							<td><input type="radio" id="health" name="raction" value="health"> Show health status <br /> 
							<input type="radio" id="notify" name="raction" value="notify"> Notify unhealthy pool owners <br /> 
							<input type="radio" id="schedule" name="raction" value="schedule"> Schedule maintenance <br />
							<input type="radio" id="reschedule" name="raction" value="reschedule"> Reschedule failed jobs now <br /></td>
						</tr>
					</table>
					<br />
					
					<div style="display: none;" id="actionconditional2">
						<table border=0 cellpadding=2 cellspacing=2>
							<tr valign=top>
								<td><b>Shutdown Required &nbsp;</b></td>
								<td><input type="radio" id="shutdown" name="rshutdown" value="shutdownall" checked> Yes <br /> 
								<input type="radio" id="skipshutdown" name="rshutdown" value="skipshutdownall"> No <br /></td>
							</tr>
							<tr valign=top>
								<td><b>Drain Tess nodes &nbsp;</b></td>
								<td><input type="radio" id="drain" name="rdrain" value="drain"> Yes <br /> 
								<input type="radio" id="skipdrain" name="rdrain" value="skipdrain" checked> No <br /></td>
							</tr>
						</table>
						<br />
						<b>Skip Health Check </b> 
						<input id="skippools" type="text" name="skippools" class="input-xlarge" value="" placeholder="Pool1, Pool2, DB-cluster">
						<br />
						<b>Reference CR &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b> 
						<input id="refcr" type="text" name="refcr" class="input-xlarge" value="" placeholder="CHG2345678">
						<br /><br />
					</div>

					<div style="display: none;" id="actionconditional">
						<table border=0 cellpadding=2 cellspacing=2>
							<tr valign=top>
								<td><b>Schedule Start &nbsp;&nbsp;</b></td>
								<td>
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
								</select>
								</td>
							</tr>
						</table>

						<br /> <b>Duration &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
						<input id="duration" type="text" name="duration" value="" placeholder="Maintenance duration in mins"> 
						<br /> <b>Contact &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b> 
						<input id="contact" type="text" name="contact" value="" placeholder="DL to contact">
					</div>

					<br /> <input class="btn btn-primary"
						style="position: relative; top: 10px; width: 180px" type="submit"
						value="Submit">
				</form>
			</div>
		</div>

		<% if (result != null) {
			int status = it.getStatus().getStatusCode(); 
			String msg = it.getStatus().getMessage(); %>
		<br>
		<h4><%=msg%></h4>
		<br>
		<% if (StringUtils.contains(msg, "health")) {
			List<Entity> hosts = result.getResult();
			if (hosts != null && hosts.size() > 0) { %>
				<% if (StringUtils.contains(msg, "Cassini health")) { %>
					<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Ping Status</th>
								<th>Column</th>
								<th>Pool</th>
								<th>Vcluster</th>
								<th>Health Status</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : hosts) {  %>
							<tr>
								<td><%=host.get("assetid")%></td>
								<td><%=host.get("hostname")%></td>
								<td><%=host.get("ping_status")%></td>
								<td><%=host.get("column")%></td>
								<td><%=host.get("pool")%></td>
								<td><%=host.get("vcluster")%></td>
								<% if (StringUtils.contains(host.get("health_status"), "unhealthy") || StringUtils.contains(host.get("health_status"), "not")) { %>
									<td><font color="red"><%=host.get("health_status")%></font></td>
								<% } else { %>
									<td><%=host.get("health_status")%></td>
								<% } %>
							</tr>
							<% } %>
						</tbody>
					</table>
		<% } else if (StringUtils.contains(msg, "Tess health")) { %>
			<table id="table2" class="tablesorter table table-bordered table-striped table-condensed">
			<thead>
				<tr>
					<th>Asset</th>
					<th>Fqdn</th>
					<th>Fault Domain</th>
					<th>Pool</th>
				</tr>
			</thead>
			<tbody>
				<% for (Entity host : hosts) { %>
				<tr>
					<td><%=host.get("assetid")%></td>
					<td><%=host.get("fqdn")%></td>
					<td><%=host.get("faultdomain")%></td>
					<td><%=host.get("nodepool")%></td>
				</tr>
				<% } %>
			</tbody>
			</table>
		<% } else { %>
			<table id="table3" class="tablesorter table table-bordered table-striped table-condensed">
			<thead>
				<tr>
					<th>Asset</th>
					<th>Hostname</th>
					<th>Ping Status</th>
					<th>Salt Status</th>
					<% if (StringUtils.contains(msg, "C3 health")) { %>
						<th>App Status</th>
						<th>Unhealthy Pools</th>
						<th>Advance Notice</th>
						<th>Comments</th>
					<% } %>
				</tr>
			</thead>
			<tbody>
				<% for (Entity host : hosts) {  %>
				<tr>
					<td><%=host.get("assetid")%></td>
					<td><%=host.get("hostname")%></td>
					<td><%=host.get("ping_status")%></td>
					<% if (StringUtils.equalsIgnoreCase(host.get("salt_status"), "offline") || 
							StringUtils.equalsIgnoreCase(host.get("salt_status"), "cmd-failure")) { %>
						<td><font color="red"><%=host.get("salt_status")%></font></td>
					<% } else { %>
						<td><%=host.get("salt_status")%></td>
					<% } %>
					<% if (StringUtils.contains(msg, "C3 health")) { %>
						<% if (StringUtils.equalsIgnoreCase(host.get("app_status"), "unhealthy")) { %>
							<td><font color="red"><%=host.get("app_status")%></font></td>
						<% } else { %>
							<td><%=host.get("app_status")%></td>
						<% } %>
						<td><%=host.get("unhealthy_apps")%></td>
						<td><%=host.get("advance_notice")%></td>
						<td><%=host.get("comment")%></td>
					<% } %>
				</tr>
				<% } %>
			</tbody>
		</table>
		<% } %>
		<% } %>
		<% } %>
		<% } %>

	</div>
</div>

<script type="text/javascript">
	
	function validateForm() {		
		return true;
	}
	
	$('#source').on('change', function () {
		if (this.value == 'rack') {
		    $("#rackconditional").show();
		} else {
		    $("#rackconditional").hide();
		}
	});
	
	$('#source').on('change', function () {
		if (this.value == 'parenttag') {
		    $("#parenttagconditional").show();
		} else {
		    $("#parenttagconditional").hide();
		}
	});
	
	$('#source').on('change', function () {
		if (this.value == 'asset') {
		    $("#assetconditional").show();
		} else {
		    $("#assetconditional").hide();
		}
	});
	
	$('#source').on('change', function () {
		if (this.value == 'switch') {
		    $("#switchconditional").show();
		} else {
		    $("#switchconditional").hide();
		}
	});
	
	var actionconditionalContent2 = $('#actionconditional2'),
	group = $('input[type=radio][name=raction]');
	group.change(function() {
		actionconditionalContent2.toggle(group.filter(':checked').val() === 'schedule');
	}).change();
	
	var actionconditionalContent = $('#actionconditional'),
	group = $('input[type=radio][name=raction]');
	group.change(function() {
		actionconditionalContent.toggle(group.filter(':checked').val() === 'notify' || group.filter(':checked').val() === 'schedule');
	}).change();
	
</script>
<%@include file="../../apifooter.jsp"%>