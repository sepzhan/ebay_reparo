<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<style>
.popover {
  position: absolute;
  top: 0;
  left: 0;
  z-index: 1010;
  display: none;
  max-width: 600px;
  padding: 1px;
  text-align: left;
  white-space: normal;
  background-color: #ffffff;
  border: 1px solid #ccc;
  border: 1px solid rgba(0, 0, 0, 0.2);
  -webkit-border-radius: 6px;
     -moz-border-radius: 6px;
          border-radius: 6px;
  -webkit-box-shadow: 0 5px 10px rgba(0, 0, 0, 0.2);
     -moz-box-shadow: 0 5px 10px rgba(0, 0, 0, 0.2);
          box-shadow: 0 5px 10px rgba(0, 0, 0, 0.2);
  -webkit-background-clip: padding-box;
     -moz-background-clip: padding;
          background-clip: padding-box;
}
</style>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="unpingablevms" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No down servers/vms found.</b>
<% } else {
    Entity metadata = result.getMetadata();
    String ipselected = null;
%>
	<table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>VMs need Ack(Dev)</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td>These failure reasons indicates our auto-remediation won't help. We intend to communicate with our users and work together to fix them.This Wiki page described the failure reasons which are likely caused by the VM image or VM settings itself.</br>
    <a href="https://wiki.vip.corp.ebay.com/display/C3DEV/Un-auto-recoverable+VM+Error+Code">Un-auto-recoverable VM Error Codes</a></td>
    </tr></tbody></table>
    <%
    Map<String, Integer> faultmap = result.getMap("reason", false, true);
    if (faultmap != null && faultmap.size() > 0) {
    %>
        <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Faults</b></td>
    <%
            TreeSet<String> sorted = new TreeSet(faultmap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = faultmap.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Reason']);"><h4><%=count%></h4></div></td>
    <%
            }
    %>
        </tr></table>
        <% } %>
    
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed">
    	<thead>
    		<tr>
    			<th>IP</th>
    			<th >FQDN</th>
    			<th >Reason</th>
    			<th>Days Down</th>
    			<th>Last Unpingable Shark Action</th>
    		</tr>
    	</thead>
    	<% for (Entity c3vms : result.getResult()) { %>
	    	<tr>
	    		<td><a onClick="$('body').addClass('loading');" href="/reparo/servers/<%=c3vms.get(StateConstants.IP)%>"><%=c3vms.get(StateConstants.IP)%></a></td>
	    		<td><%=c3vms.get(StateConstants.KVMFQDN)%></td>
	    		<td><%=c3vms.get("reason")%></td>
	    		<td><%=c3vms.get("noofdays")%></td>
	    		<td> 
	    		     <% String msgset = c3vms.contains("msgset")? c3vms.get("msgset"):null;
	    		     if (msgset != null && msgset.equalsIgnoreCase("true")) {
	    		    	 List<Entity> msgentities = c3vms.getChildren("messages");
	    		    	 if (msgentities!=null && msgentities.size()>0) {
	    		     %> 
	    		     
	    				<a href="javascript://"  data-toggle="popover" data-trigger="onhover" title="Activity Messages" data-content="<table><th>Date</th><th>Action</th><%for(Entity en : msgentities){ %>
	    				<tr><td><%=en.get("date")%></td><td><%=en.get("message")%></td></tr><%} %></table>"><i class="icon-search"></i></a>
	    				
	    			<% }} %>&nbsp;&nbsp;&nbsp;<%=c3vms.get("lastaction")%>
	    		</td>
	    	</tr>
    	<% } %>
    </table> 
</div>

 <div class="modal fade hide" id="ip-popup">
    <div class="modal-header">
    <a class="close" data-dismiss="modal">&times;</a>
    <h3>UnpingableVM shark actions</h3>
    </div>
    <div class="modal-body">    
   		<input  type="hidden" name="ip" id="ip" value="">
    </div>
    <div class="modal-footer">
    <a href="#" class="btn" data-dismiss="modal">OK</a>
    </div>
    </form>
</div>

<script type="text/javascript">
	$("#sTable").tablesorter();
    
    function opendialog(ip) {
        $("#ip").val(ip);
    	$("#ip-popup").modal('show');
    }
    $(document).ready(function(){
        $('[data-toggle="popover"]').popover({
            placement : 'bottom',
            html : true
        });
    });
</script>
<% } %>
<%@include file="../apifooter.jsp"%>
