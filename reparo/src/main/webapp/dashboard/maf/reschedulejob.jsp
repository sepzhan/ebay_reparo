<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.Calendar" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="reschedulejob" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Reschedule MAF Job
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        Entity metaData = result.getMetadata();
        String jobid = metaData.get("jobid");
        String user = null;
        if (!StringUtils.isBlank(it.getFilter())) {
            user = it.getFilter();
        }
        %>
        
        <span style="float:right">
        <br />
        <a href="/dashboard/maf/index.jsp">MAF</a> &nbsp;/&nbsp;
        <% if (!StringUtils.isBlank(user)){ %>
        	<a href="/reparo/maf/jobs?days=<%=PaasContext.getProperty("maf.jobs.history.days")%>&user=<%=user%>">My Jobs</a>
        <% } else { %>
        	<a href="/reparo/maf/jobs?days=<%=PaasContext.getProperty("maf.jobs.history.days")%>">All Jobs</a>
        <% } %>
    	</span>
    	
        <div class="box-table"><div class="content-inner">
        
        <form method="POST" action="/reparo/maf/reschedulejob" onsubmit="return validateForm()">
        <input id="jobid" type="hidden" name="jobid" value="<%=jobid%>">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>MAF Jobid &nbsp;&nbsp;</b></td>
			<td> <%=jobid%> <br /><br /></td>
		</tr>
		
		<tr valign=top>
			<td><b>Start Time </b></td>
			<td> Date: &nbsp;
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
		</td>
		</tr>

        </table>

        <br/><br/>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <% if (result != null) {
	        int status = it.getStatus().getStatusCode();
			if(status == 200){ %>
					<br>
					<h4><%=it.getStatus().getMessage() %></h4>
			<% } %>
		<% } %>

    </div>
</div>

<script type="text/javascript">
	
	function validateForm() {
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>