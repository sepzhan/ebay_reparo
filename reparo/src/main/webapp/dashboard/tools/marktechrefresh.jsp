<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Mark Racks as Tech Refresh
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>
        <div class="box-table"><div class="content-inner">
        Please provide RackIDs and CR ticket as input. This tool marks the healthStatus field in CMS as TechRefresh both at rack and asset server level (for all the assets of the rack). It also disables all the C3 Hypervisors in these racks assuming that they should not be offboarded.
        <br/><br/>
        <form method="POST" action="/reparo/tools/marktechrefresh"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Racks </b></td><td>
            <textarea name="RackIDs" class="span10" rows="15" placeholder="LVS:LVS02:01-710:08:02, SLC:SLC03:01-710:08:03" required style="width: 500px;"></textarea>
            </td></tr>
        <tr valign=top><td><b>Reason</b></td><td>
  		<input id="reason" type="text" name="reason" class="input-xlarge" value="">
  		</td></tr>
  		<tr valign=top><td><b>Requested By</b></td><td>
  		<input id="byuser" type="text" name="byuser" class="input-xlarge" value="" placeholder="Username or DL to contact">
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
			<tr><th> Rack </th> <th> Job ID </th></tr>
				<% for (Entity job : result.getResult()) {  %>
					<tr><td><%=job.getName()%></td>
					<td> <a href="<%=StringUtils.replace(job.get("jobid"), "|", "%7C")%>"><%=job.get("jobid")%></a></td></tr>
				<% } %>
			</table>
			<%	} %>
		<%	} %>
    </div>
</div>

<script type="text/javascript">
	function validateForm() {
		if($('#ticketid').val() == '') {
			alert('Please enter the CR ticket.');
			return false;
		}	
		return true;
	}
</script>
<%@include file="../../apifooter.jsp"%>
