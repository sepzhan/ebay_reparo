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
			<i class="icon-wrench"></i> Notify Unhealthy Pool Owners and Schedule (if they agree)
		</div>
		<%
        EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>

			<div class="box-table">
				<div class="content-inner">

					<span style="float: right">
						<a href="/dashboard/maf/index.jsp">MAF</a> &nbsp;
					</span>

					<form method="POST" action="/reparo/maf/scheduleperipheral" onsubmit="return validateForm()">

						<%
						Entity metaData = result.getMetadata();
						String mainttype = metaData.get("mainttype");
						String htype = "";
						if (StringUtils.equalsIgnoreCase(mainttype, "Hardware")) {
							htype = "(Part Replacement)";
						}
						String firmwaretype = metaData.get("firmwaretype");
						if (StringUtils.equalsIgnoreCase(mainttype, "Firmware")) {
							htype = "(" + firmwaretype + ")";
						}
						String bios = metaData.get("bios");
						String bmc = metaData.get("bmc");
						String source = metaData.get("source"); 
						String target = metaData.get("target");
						String hasTess = metaData.get("hasTess");
						String hasDint = metaData.get("hasDint");
						String hasHadoopMaster = metaData.get("hasHadoopMaster");
						String hasFaultyLoms = metaData.get("hasFaultyLoms");
						String fpools = "";
						if (metaData.contains("failedPools")) {
							fpools = metaData.get("failedPools");
						}
						String estimate = "";
						if (metaData.contains("estimate")) {
							estimate = metaData.get("estimate");
						}
						%>
						
						<input id="mainttype" type="hidden" name="mainttype" value="<%=mainttype%>">
						<input id="bios" type="hidden" name="bios" value="<%=bios%>">
						<input id="bmc" type="hidden" name="bmc" value="<%=bmc%>">
						<input id="source" type="hidden" name="source" value="<%=source%>">
						<input id="target" type="hidden" name="target" value="<%=target%>">
						<input id="estimate" type="hidden" name="estimate" value="<%=estimate%>">
						<input id="hasfaultyloms" type="hidden" name="hasfaultyloms" value="<%=hasFaultyLoms%>">
						
						<table border=0 cellpadding=2 cellspacing=2>  
							<tr valign=top><td><b>Maintenance Type &nbsp;&nbsp;&nbsp;&nbsp;</b></td>
	        					<td> <%=mainttype%> <%=htype%> <br /><br /></td>
		        			</tr>
			        		<tr valign=top><td><b>Target Type &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b></td>
			        			<td> <%=source%> <br /><br /></td></tr>
			        		<tr valign=top><td><b>Target &nbsp;&nbsp;</b></td>
			        			<td> <%=target%> <br /><br /></td></tr>
			            	<tr valign=top>
								<td><b>Action </b></td>
								<td>
								<input type="radio" id="notify" name="raction" value="notify"> Notify Unhealthy Pool Owners (C3 & Tess)<br />
								<input type="radio" id="schedule" name="raction" value="schedule"> Schedule maintenance <br />
								</td>
							</tr>
				        </table>
				        <br />
				        
				        <div style="display: none;" id="actionconditional1">
							<table border=0 cellpadding=2 cellspacing=2>
								<tr valign=top>
									<td><b>Intended Start Time </b></td>
									<td>
									Date: &nbsp;
									<select id="ndate" name="ndate" style="width: 150px;">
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
									<select id="nhour" name="nhour" style="width: 50px;">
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
									<select id="nmin" name="nmin" style="width: 50px;">
										<option value="00">00</option>
										<option value="10">10</option>
										<option value="20">20</option>
										<option value="30">30</option>
										<option value="40">40</option>
										<option value="50">50</option>
									</select> &nbsp;&nbsp;
									PT (UTC - 7)
									</td>
								</tr>
								<tr valign=top>
									<td><b>Duration</b></td>
									<td>
									<input id="nduration" type="text" name="nduration" class="input-xlarge" value="" placeholder="Maintenance duration in mins">
									</td>
								</tr>
								<tr valign=top>
									<td><b>Contact</b></td>
									<td>
									<input id="ncontact" type="text" name="ncontact" class="input-xlarge" value="" placeholder="DL to contact">
									</td>
								</tr>
							</table>
						</div>
						
						<div style="display: none;" id="actionconditional2">						
							<table border=0 cellpadding=2 cellspacing=2>  
								<tr valign=top>
									<td><b>Disable Health Checks</b></td>
									<td>
									<input id="skippools" type="text" name="skippools" class="input-xlarge" value="<%=fpools%>" placeholder="Pool1, Pool2, DB-cluster">
									</td>
								</tr>
								<% if (StringUtils.equalsIgnoreCase(mainttype, "Peripheral")) { %>
									<tr valign=top>
										<td><b>Shutdown Required </b></td>
										<td>
										<% if (StringUtils.equalsIgnoreCase(source, "Switch")) { %>
											<input type="radio" id="shutdown" name="rshutdown" value="shutdownall"> Yes <br /> 
											<input type="radio" id="skipshutdown" name="rshutdown" value="skipshutdownall" checked> No <br /><br />
										<% } else { %>
											<input type="radio" id="shutdown" name="rshutdown" value="shutdownall" checked> Yes <br /> 
											<input type="radio" id="skipshutdown" name="rshutdown" value="skipshutdownall"> No <br /><br />
										<% } %>
										</td>
									</tr>
								<% } %>
								<% if (StringUtils.equalsIgnoreCase(hasTess, "true")) { %>
									<tr valign=top>
										<td><b>Drain Tess nodes </b></td>
										<td>
										<input type="radio" id="drain" name="rdrain" value="drain"> Yes <br /> 
										<input type="radio" id="skipdrain" name="rdrain" value="skipdrain" checked> No <br /><br />
										</td>
									</tr>
								<% } %>
								<tr valign=top>
									<td><b>Reference Ticket</b></td>
									<td>
									<input id="refcr" type="text" name="refcr" class="input-xlarge" value="">
									</td>
								</tr>
								<tr valign=top>
									<td><b>Start Time </b></td>
									<td>
									<input type="radio" id="now" name="rstart" value="now"> Now <br /> 
									<input type="radio" id="time" name="rstart" value="time"> 
									Date: &nbsp;
									<select id="date" name="date" style="width: 150px;">
										<%
										Calendar c1 = Calendar.getInstance(); 
										SimpleDateFormat ft1 = new SimpleDateFormat("MMM dd, yyyy (E)");
										SimpleDateFormat sft1 = new SimpleDateFormat("yyyy-MM-dd");
										for (int i=0; i<14; i++) { 
										%>
											<option value="<%=sft1.format(c1.getTime())%>"><%=ft1.format(c1.getTime())%></option>
										<% 
										c1.add(Calendar.DAY_OF_MONTH, 1);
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
									</td>
								</tr>
								<tr valign=top>
									<td><b>Duration</b></td>
									<td>
									<input id="duration" type="text" name="duration" class="input-xlarge" value="" placeholder="Maintenance duration in mins">
									</td>
								</tr>
								<tr valign=top>
									<td><b>Contact</b></td>
									<td>
									<input id="contact" type="text" name="contact" class="input-xlarge" value="" placeholder="DL to contact">
									</td>
								</tr>							
					  			        	    
				        	</table>
				        	
				        	<% if (StringUtils.equalsIgnoreCase(hasDint, "true")) { %>
				        		<br/>
				        		<input type="checkbox" name="hasdintapproval" value="true"> <b> Received approval from DINT team?</b>
        						<br/>
				        	<% } %>
				        	
				        	<% if (StringUtils.equalsIgnoreCase(hasHadoopMaster, "true")) { %>
				        		<br/>
				        		<input type="checkbox" name="hashmapproval" value="true"> <b> Received approval from Hadoop-Services team?</b>
        						<br/>
				        	<% } %>
				        	
			        	</div>
			        
			        	<br /> 
			        	<input class="btn btn-primary" style="position: relative; top: 10px; width: 180px" type="submit" value="Submit">
						
					</form>
				</div>
			</div> 
			<% if (result != null) {
				int status = it.getStatus().getStatusCode(); 
				String msg = it.getStatus().getMessage(); %> <br>
				<h4><%=msg%></h4> 
				<br>
				<% 
				Entity fresult = result.getSingle();
				List<Entity> zhosts = fresult.getChildren("zoomHealthResult");
				List<Entity> shosts = fresult.getChildren("storageHealthResult");
				List<Entity> hhosts = fresult.getChildren("hadoopHealthResult");
				List<Entity> chosts = fresult.getChildren("cassiniHealthResult");
				List<Entity> c3hosts = fresult.getChildren("c3HealthResult");
				List<Entity> thosts = fresult.getChildren("tessHealthResult");
				
				if (zhosts != null && zhosts.size() > 0) { %>
					<h4><%=fresult.get("zoomHealthMessage")%></h4>
					<br>
					<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Salt Status</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : zhosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("rr")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("lom_status")%></td>
									<% if (StringUtils.equalsIgnoreCase(host.get("salt_status"), "offline") || 
										StringUtils.equalsIgnoreCase(host.get("salt_status"), "cmd-failure")) { %>
										<td><font color="red"><%=host.get("salt_status")%></font></td>
									<% } else { %>
										<td><%=host.get("salt_status")%></td>
									<% } %>
								</tr>
							<% } %>
						</tbody>
					</table>
				<% } %>
				
				<% if (shosts != null && shosts.size() > 0) { %>
					<h4><%=fresult.get("storageHealthMessage")%></h4>
					<br>
					<table id="table6" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Storage Type</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : shosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("rr")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("lom_status")%></td>
									<td><%=host.get("storage_type")%></td>
								</tr>
							<% } %>
						</tbody>
					</table>
				<% } %>
				
				<% if (hhosts != null && hhosts.size() > 0) { %>
					<h4><%=fresult.get("hadoopHealthMessage")%></h4>
					<br>
					<table id="table2" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : hhosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("rr")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("lom_status")%></td>
								</tr>
							<% } %>
						</tbody>
					</table>
				<% } %>
				
				<% if (c3hosts != null && c3hosts.size() > 0) { %>
					<h4><%=fresult.get("c3HealthMessage")%></h4>
					<br>
					<table id="table3" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Salt Status</th>
								<th>App Status</th>
								<th>Unhealthy Pools</th>
								<th>Advance Notice</th>
								<th>Comments</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : c3hosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("rr")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("lom_status")%></td>
									<% if (StringUtils.equalsIgnoreCase(host.get("salt_status"), "offline") || 
										StringUtils.equalsIgnoreCase(host.get("salt_status"), "cmd-failure")) { %>
										<td><font color="red"><%=host.get("salt_status")%></font></td>
									<% } else { %>
										<td><%=host.get("salt_status")%></td>
									<% } %>
									<% if (StringUtils.equalsIgnoreCase(host.get("app_status"), "unhealthy")) { %>
										<td><font color="red"><%=host.get("app_status")%></font></td>
									<% } else { %>
										<td><%=host.get("app_status")%></td>
									<% } %>
									<td><%=host.get("unhealthy_apps")%></td>
									<td><%=host.get("advance_notice")%></td>
									<td><%=host.get("comment")%></td>
								</tr>
							<% } %>
						</tbody>
					</table>
				<% } %>
				
				<% if (chosts != null && chosts.size() > 0) { %>
					<h4><%=fresult.get("cassiniHealthMessage")%></h4>
					<br>
					<table id="table4" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Column</th>
								<th>Pool</th>
								<th>Vcluster</th>
								<th>Health Status</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : chosts) {  %>
							<tr>
								<td><%=host.get("assetid")%></td>
								<td><%=host.get("hostname")%></td>
								<td><%=host.get("rr")%></td>
								<td><%=host.get("ping_status")%></td>
								<td><%=host.get("lom_status")%></td>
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
				<% } %>
				
				<% if (thosts != null && thosts.size() > 0) { %>
					<h4><%=fresult.get("tessHealthMessage")%></h4>
					<br>
					<table id="table5" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Rack</th>
								<th>Fqdn</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Fault Domain</th>
								<th>Tess Cluster</th>
								<th>Dedicated</th>
								<th>Pool</th>
								<th>Role</th>
								<th>Comments</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : thosts) { %>
							<tr>
								<td><%=host.get("assetid")%></td>
								<td><%=host.get("rackid")%></td>
								<td><%=host.get("fqdn")%></td>
								<td><%=host.get("rr")%></td>
								<td><%=host.get("ping_status")%></td>
								<td><%=host.get("lom_status")%></td>
								<td><%=host.get("faultdomain")%></td>
								<td><%=host.get("cluster")%></td>
								<td><%=host.get("dedicated")%></td>
								<td><%=host.get("nodepool")%></td>
								<td><%=host.get("role")%></td>
								<td><%=host.get("comments")%></td>
							</tr>
							<% } %>
						</tbody>
					</table> 
				<% } %>
			<% } %>
		
	</div>
</div>

<script type="text/javascript">
	
	function validateForm() {		
		return true;
	}
	
	var actionconditionalContent1 = $('#actionconditional1'),
	group = $('input[type=radio][name=raction]');
	group.change(function() {
		actionconditionalContent1.toggle(group.filter(':checked').val() === 'notify');
	}).change();
	
	var actionconditionalContent2 = $('#actionconditional2'),
	group = $('input[type=radio][name=raction]');
	group.change(function() {
		actionconditionalContent2.toggle(group.filter(':checked').val() === 'schedule');
	}).change();
	
</script>
<%@include file="../../apifooter.jsp"%>