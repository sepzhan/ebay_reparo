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
						<a href="/dashboard/maf/index.jsp">MAF</a> &nbsp;/&nbsp;
						<a href="/dashboard/maf/validateperipheraltarget.jsp">Peripheral</a>
					</span>

					<form method="POST" action="/reparo/maf/scheduleperipheral" onsubmit="return validateForm()">

						<%
						Entity metaData = result.getMetadata(); 
						String source = metaData.get("source"); 
						String target = metaData.get("target");
						String hasTess = metaData.get("hasTess");
						%>
						
						<input id="source" type="hidden" name="source" value="<%=source%>">
						<input id="target" type="hidden" name="target" value="<%=target%>">
						
						<table border=0 cellpadding=2 cellspacing=2>  
				        		<tr valign=top><td><b>Target Type &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b></td>
				        			<td> <%=source%> <br /><br /></td></tr>
				        		<tr valign=top><td><b>Target &nbsp;&nbsp;</b></td>
				        			<td> <%=target%> <br /><br /></td></tr>
				            	<tr valign=top>
								<td><b>Action </b></td>
								<td>
								<input type="radio" id="notify" name="raction" value="notify"> Notify Unhealthy Pool Owners <br /> 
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
									</select>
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
									<input id="skippools" type="text" name="skippools" class="input-xlarge" value="" placeholder="Pool1, Pool2, DB-cluster">
									</td>
								</tr>
					        		<tr valign=top>
									<td><b>Shutdown Required </b></td>
									<td>
									<input type="radio" id="shutdown" name="rshutdown" value="shutdownall" checked> Yes <br /> 
									<input type="radio" id="skipshutdown" name="rshutdown" value="skipshutdownall"> No <br /><br />
									</td>
								</tr>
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
									<td><b>Reference CR</b></td>
									<td>
									<input id="refcr" type="text" name="refcr" class="input-xlarge" value="" placeholder="CHG2345678">
									</td>
								</tr>
								<tr valign=top>
									<td><b>Start Time </b></td>
									<td>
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
									</select>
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
										<th>Role</th>
										<th>Comments</th>
									</tr>
								</thead>
								<tbody>
									<% for (Entity host : hosts) { %>
									<tr>
										<td><%=host.get("assetid")%></td>
										<td><%=host.get("fqdn")%></td>
										<td><%=host.get("faultdomain")%></td>
										<td><%=host.get("nodepool")%></td>
										<td><%=host.get("role")%></td>
										<td><%=host.get("comments")%></td>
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
