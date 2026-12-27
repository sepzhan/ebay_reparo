<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="peripheralmaintenance" />
</jsp:include>
<div class="resultdata">
	<div class="span11" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-wrench"></i> Validate Targets
		</div>
		<%
        EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>
		<div class="box-table">
			<div class="content-inner">
			
			<span style="float:right">
				<a href="/dashboard/maf/index.jsp">MAF</a>
			</span>

				<form method="POST" action="/reparo/maf/validateperipheraltarget"
					onsubmit="return validateForm()">
					
					<input id="mainttype" type="hidden" name="mainttype" value="Peripheral">
				
					<table border=0 cellpadding=2 cellspacing=2>
						<tr valign=top><td><b>Maintenance Type &nbsp;&nbsp;&nbsp;</b></td>
							<td> Peripheral <br /><br /></td>
						</tr>
				        <tr valign=top><td><b>Target Type</b></td><td>
				            <select id="source" name="source">
								<option value="-1">---select---</option>
								<option value="Rack">Rack ID</option>
								<option value="ParentTag">Parent Tag</option>
								<option value="Switch">Switch</option>
								<option value="Asset">Asset ID</option>
							</select>
				        </td></tr>
				        <tr valign=top><td><b>Target</b></td><td>
				            <input id="target" type="text" name="target" class="input-xlarge" required>
				        </td></tr>
				        <tr valign=top><td><b>Validation Type</b></td>
					        <td>
					        <input type="radio" id="lomonly" name="rvtype" value="lomonly"> LOM check only <br /> 
					        <input type="radio" id="schedulenoshutdown" name="rvtype" value="schedulenoshutdown"> Plan to schedule without asset shutdown (Health check only) <br />
					        <input type="radio" id="scheduleshutdown" name="rvtype" value="scheduleshutdown"> Plan to schedule with asset shutdown (LOM and Health check) <br /><br />
					        </td>
				        </tr>
			        </table>
			        
			        <br /> 
			        <input class="btn btn-primary" style="position: relative; top: 10px; width: 180px" type="submit" value="Validate">
				</form>
			</div>
		</div>
		
		<% if (result != null) {
			int status = it.getStatus().getStatusCode(); 
			String msg = it.getStatus().getMessage(); %>
			<br>
			<h4><%=msg%></h4>
			<br>
		<% } %>
		
	</div>
</div>

<script type="text/javascript">
	
	function validateForm() {		
		return true;
	}
	
</script>
<%@include file="../../apifooter.jsp"%>