<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="requestparts" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Request Parts For Faulty Hardware Replacement
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        %>
        <div class="box-table"><div class="content-inner">
        
        <form method="POST" action="/reparo/maf/requestparts"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Input Source</b></td><td>
            <select id="source" name="source">
            <option value="-1">--select source--</option>
            <option value="hostlist">List of Assets</option>
            <option value="rack">Rack ID</option>
            <option value="cmsquery">CMS Query</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>SASRV Title</b></td><td>
            <input id="title" type="text" name="title" class="input-xlarge" placeholder="Replace failed DIMM" required>
        	    </td></tr>
        	<tr valign=top><td><b>SASRV Description</b></td><td>
            <input id="description" type="text" name="description" class="input-xlarge" placeholder="Detailed error message regarding faulty hardware and new part specifications" required>
        	    </td></tr>
        	    
        </table>
        
        <div style="display:none;" id="rackconditional">
  		<br/><b>Rack ID &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
  		<input id="rackid" type="text" name="rackid" value="" placeholder="Enter rack id">
  		</div>
  		
  		<div style="display:none;" id="cmsconditional">
        <br/><b>CMS Query <a rel="popover"  data-content="Accepts CMS query that returns a list of Asset IDs"><i class="icon-question-sign"></i></a> &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
        <textarea id="cmsquery" name="cmsquery" class="span10" rows="15" placeholder="Rack[@resourceId=&quot;LVS:LVS03:01-0300:13:01&quot;].assets{@resourceId}" style="width: 500px;"></textarea>
        	</div>
        	
        	<div style="display:none;" id="listconditional">
        <br/><b>List of Assets <a rel="popover"  data-content="Accepts list of hosts that are new-line/comma separated"><i class="icon-question-sign"></i></a>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</b>
        <textarea id="hosts" name="hosts" class="span10" rows="15" placeholder="ASSET00123123, ASSET00321321" style="width: 500px;"></textarea>
        	</div>

        <br/><br/>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
        
        <% if (result != null) {
	        int status = it.getStatus().getStatusCode();
			if(status == 200){ %>
					<br>
					<h4> Output:</h4>
					<table border=1 cellpadding=2>
						<tr><th> Asset/Fqdn </th> <th> SASRV </th></tr>
						<% for (Entity job : result.getResult()) {  %>					
							<tr><td><%=job.getName()%></td>
							<td><%=job.get("sasrv")%></td>
							</tr>
						<% } %>
					</table>
			<% } %>
		<% } %>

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
	
	function validateForm() {
		if($('#title').val() == '') {
			alert('Please enter the SASRV title.');
			return false;
		}
		if($('#description').val() == '') {
			alert('Please enter the SASRV description.');
			return false;
		}
		return true;
	}
</script>

<%@include file="../../apifooter.jsp"%>