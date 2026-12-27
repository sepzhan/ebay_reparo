<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="bootstrapRack" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
%>
    <span style="float:right">
        <a href="#validaterackjob" data-toggle="modal">Validate Rack</a>
        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
        	<br/><a href="#deleterackcompute" data-toggle="modal">Delete Computes in Rack</a>
        <% } %>       
        <br/><a href="#unbootstraprack" data-toggle="modal">Unbootstrap Rack</a>
        <br/><a href="#pxebootrack" data-toggle="modal">PXE Boot Rack</a>
        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <br/><a href="#bootstraprack" data-toggle="modal">Bootstrap Rack</a>
        <% } %>
    </span>

    <div class="modal fade hide" id="validaterackjob">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Validate Rack (LOM/SKU) Job</h3>
        </div>
        <div class="modal-body">
        <form id="vrj-form" method="POST" enctype="multipart/form-data"
            onsubmit="if($('#vrj-rackid').val() == '' || $('#rackProfile').val() == '') {alert('Please enter a rack and rack profile to validate');return false}">
        <input type="text" id="vrj-rackid" name="vrj-rackid" class="input-xxlarge" placeholder="LVS:LVS01:01-400:1" value="">
        <input type="text" id="rack-profile" name="rackProfile" class="input-xxlarge" placeholder="P1G2" value="">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="validateRackJob()">Validate Rack</a>
        </div>
    </div>
    <div class="modal fade hide" id="bootstraprack">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Bootstrap Non-Stratus Rack</h3>
        </div>
        <div class="modal-body">
        <form id="br-form" method="POST" >
        <input type="text" id="br-rackid" name="br-rackid" class="input-xxlarge" placeholder="LVS:LVS01:01-400:1" value="">
        <input type="text" id="ticketid" name="ticketid" class="input-xxlarge" placeholder="SARSVTicket" value="">
        <input type="text" id="profile" name="profile" class="input-xxlarge" placeholder="Rack Profile" value="">
        <h5>Reserved Resource: 
        <select id="reservedResource" name="reservedResource">
        	<option value="-1">--select one--</option>	
        <% for (String rr : PaasContext.getListProperty("ReservedResources.available")) { %>
            <option value="<%=rr%>" ><%=rr %></option>
        <% } %>
        </select></h5>
        <h5>Resource Capability: 
        <select id="resourceCapability" name="resourceCapability">
        	<option value="-1">--select one--</option>	
        <% for (String rc : PaasContext.getListProperty("ResourceCapability.available")) { %>
            <option value="<%=rc%>"><%=rc%></option>
        <% } %>
        </select></h5>
        <h5>Select bootstrap pass criteria: <select type="text" name="bootstrapPassCriteria" id="bootstrapPassCriteria" placeholder="90">
 				 <option value="90">90</option>
 				 <option value="80">80</option>
  				<option value="70">70</option>
 				 <option value="50">50</option>
			</select></h5>
		<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
			<h5><input type="checkbox" name="createCompute" id="CreateCompute"> Create Compute 
			</h5>
		<% } %>
			<h5><input type="checkbox" name="validateRack" id="validateRack"> Validate Rack</h5>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="bootstrapRack()">Bootstrap</a>
        </div>
    </div>
    <div class="modal fade hide" id="pxebootrack">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>PXE Boot Non-Stratus Rack</h3>
        </div>
        <div class="modal-body">
        <form id="pr-form" onSubmit="pxebootRack();return false;">
        <input type="text" id="pr-rackid" name="pr-rackid" class="input-xxlarge" placeholder="LVS:LVS01:01-400:1" value="">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="pxebootRack()">PXE Assets</a>
        </div>
    </div>
    <div class="modal fade hide" id="unbootstraprack">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Unbootstrap Rack</h3>
        </div>
        <div class="modal-body">
        <form id="ur-form" method="POST" >
        <input type="text" id="ur-rackid" name="ur-rackid" class="input-xxlarge" placeholder="LVS:LVS01:01-400:1" value="">
        <div class="checkbox">
            <label>
            <input type="checkbox" name="scrub" value="true" CHECKED> <b>Scrub Assets</b>
            </label>
        </div>
        <input type="text" class="input-xxlarge" placeholder="Decom Reason" name="reason" value="">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>`
        <a href="#" class="btn btn-primary" onClick="unbootstrapRack()">Unbootstrap</a>
        </div>
    </div>
    <div class="modal fade hide" id="deleterackcompute">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Delete All Computes in a Rack</h3>
        </div>
        <div class="modal-body">
        <form id="drc-form" method="get" enctype="multipart/form-data"
            onsubmit="if($('#drc-rackid').val() == '') {alert('Please enter a rack to validate');return false}">
        <input type="text" id="drc-rackid" name="drc-rackid" class="input-xxlarge" placeholder="LVS:LVS01:01-400:1" value="">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="deleterackcompute()">Delete All Computes</a>
        </div>
    </div>

    <script type="text/javascript">
        function validateRackJob() {
            $('#validaterackjob').modal('hide');
            handleSuccess("Initiating rack validation job, please wait one moment...");
            $('body').addClass('loading');
            var url = "/reparo/racks/validate/" + $('#vrj-rackid').val().trim();
            $("#vrj-form").attr("action", url); 
            $("#vrj-form").attr("type", "POST");
            $("#vrj-form").submit();
        }
        function pxebootRack() {
            $('#pxebootrack').modal('hide');
            handleSuccess("Initiating PXE Boot of all assets in the rack, please wait one moment...");
            $('body').addClass('loading');
            window.location.href = "/reparo/racks/pxeboot/" + $('#pr-rackid').val().trim();
        }
        function bootstrapRack() {
            $('#bootstraprack').modal('hide');
            handleSuccess("Initiating rack bootstrap, please wait one moment...");
            $('body').addClass('loading');
            var url = "/reparo/bootstrap/rack/" + $('#br-rackid').val().trim();
            $("#br-form").attr("action", url); 
            $("#br-form").attr("type", "POST");
            $("#br-form").submit();
        }
        function unbootstrapRack() {
            $('#unbootstraprack').modal('hide');
            handleSuccess("Initiating rack unbootstrap, please wait one moment...");
            $('body').addClass('loading');
            var url = "/reparo/bootstrap/unbootstrap/" + $('#ur-rackid').val().trim();
            $("#ur-form").attr("action", url); 
            $("#ur-form").attr("type", "POST");
            $("#ur-form").submit();
        }
        function deleterackcompute() {
            $('#deleterackcompute').modal('hide');
            handleSuccess("Initiating delete computes inside a rack, this can take a few minutes, please wait...");
            $('body').addClass('loading');
            var url = "/reparo/racks/deletecomputes/" + $('#drc-rackid').val().trim();
            $("#drc-form").attr("action", url); 
            $("#drc-form").attr("type", "GET");
            $("#drc-form").submit();
        }
    </script>

<% if (result == null) { %>
    <b>No Racks in the bootstrap queue (ticketed).</b>
    <br />
    <a target=_blank href="http://trace.vip.ebay.com/tracenew/static/dcsm_compact.jsp"><b>DCSM Rack &amp; Roll Report</b></a>
<% } else { %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Bootstrap Racks</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Out Of SLA</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'outofsla', ['SLA Date']);"><h4><%=result.countEntities("outofsla", "true")%></h4></div></td>
    <td> &nbsp; &nbsp; <a target=_blank href="http://trace.vip.ebay.com/tracenew/static/dcsm_compact.jsp"><b>DCSM Rack &amp; Roll Report</b></a></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Rack</th><th>Ticket</th>
    <th>Title</th><th>SLA Date</th></tr></thead></tbody>
    <%
    for (Entity entity : result.getResult()) {
        pageContext.setAttribute("ticket", entity);
        boolean outofsla = "true".equals(entity.get("outofsla"));
    %>
        <tr><td nowrap>
            <a href="/reparo/racks/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.get(StateConstants.RACKID)%></a>
        </td>
        <td><a target="_blank" href="<%=(StringUtils.startsWithIgnoreCase(entity.get("sctask_number"),"SCTASK") ? (PaasContext.getProperty("snow.portal.uri") + entity.get("sctask_number")) : (Entity.SNOW_SERVICE.equals(entity.getService()) ? (PaasContext.getProperty("snow.transid.uri") + (StringUtils.isNotBlank(entity.get("id"))?entity.get("id"):entity.get("sctask_number")))  : (PaasContext.getProperty("jira.browse.uri") + "/browse/" + entity.get("id"))))%>"><%=StringUtils.isNotBlank(entity.get("sctask_number"))?entity.get("sctask_number"):entity.get("id")%></a></td>
        <td><%=StringUtils.defaultString(entity.get("title"))%></td>
        <td nowrap>
            <% if (outofsla) { %>
                <span class="alert-error"><%=entity.get("date")%></span>
            <% } else { %>
                <%=entity.get("date")%>
            <% } %>
        </td></tr>
    <% } %>
    </tbody></table>
<% } %>
    <br/><br/><b>Bootstrapping/Refurbishing a Rack</b><br/>
    Racks being repurposed from other platforms (i.e. Voyager, Hadoop) as
    Stratus racks require cleanup prior to being bootstrapped: 
    <ul>
    <li> Run <a href="#validaterackjob" data-toggle="modal">Validate Rack</a> to
        find the current state of the rack.</li>
    <li> Delete any "legacy" computes in the rack should these appear in the validation
        report.  This feature is only available to Reparo administrators and may only
        be run on non-Stratus racks. Complex racks such as QATE which have legacy
        VMs in addition to node servers may require the assistance of the IAAS team
        to property cleanup the Asset model in CMS.</li>
    <li> Run <a href="#unbootstraprack" data-toggle="modal">Unbootstrap Rack</a>
        to cleanup any metadata data in ODB and reset the rack owner.</li>
    <li> Run <a href="#validaterackjob" data-toggle="modal">Validate Rack</a> to
        check the current state of the rack.</li>
    <li> Run <a href="#pxebootrack" data-toggle="modal">PXE Boot Rack</a>
        if rack validation indicates that the servers haven't been PXEd to
        upload their current metadata.</li>
    <li> Run <a href="#validaterackjob" data-toggle="modal">Validate Rack</a> to
        verify you can now bootstrap.  If the validation report indicates still
        shows insufficient assets in a healthy state, consult the Breakfix
        team for remediation steps.</li>
    </ul>
</div>
<script type="text/javascript">
    $("#dTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
