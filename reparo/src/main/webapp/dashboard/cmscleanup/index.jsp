<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="index" />
</jsp:include>
<div class="resultdata">
	<div class="span11" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-wrench"></i> Select Object Type To Query From ES
		</div>
		<%
        EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>
		<div class="box-table">
			<div class="content-inner">
				<form method="POST" action="/reparo/cmscleanup/myobjects" onsubmit="return validateForm()">
					<br />
					<input id="user" type="hidden" name="user" value="<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>">
				
					<table border=0 cellpadding=2 cellspacing=2>
						<tr valign=top><td><b>Object Type</b></td><td>
				            <select id="type" name="type">
								<option value="-1">---select---</option>
								<option value="Asset">Asset with no app</option>								
								<!--
								<option value="Compute">Compute</option>
								<option value="ApplicationService">Application Service</option>
								-->
							</select>
				        </td></tr>
				        <tr valign=top><td><b></b></td><td>
				            <a href="/dashboard/tools/cmscleanup.jsp">Add more nodes</a>
				        </td></tr>
			        </table>
			        
			        <br /> 
			        <input class="btn btn-primary" style="position: relative; top: 10px; width: 180px" type="submit" value="Query">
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