<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.resourcegroup.ResourceGroupManager" %>
<%@include file="../header.jsp"%>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.loadJSON.js" type="text/javascript"></script>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null ? null : it.getResult()));
String filter = it != null ? it.getFilter() : null;
if (!OpsviewUtil.isType(filter)) {
    filter = OpsviewUtil.TYPES.applicationService.toString();
}
ArrayList<String> resourceTags = new ArrayList<String>();
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="<%=filter%>" />
</jsp:include>
<div class="resultdata">
<%
if (result == null) {
%>
    <b>The operations console is not available.</b>
<% } else { %>

    <form id="addForm" method="POST" action="/reparo/opsview/add" 
        onsubmit="return submitAdd();">
    <input type="hidden" name="type" value="<%=filter%>">
    <input type="hidden" name="ismonitored" value="true">
    <input type="hidden" id="data" name="data" value="">
    <% if (filter.equals(OpsviewUtil.TYPES.container.toString())) { %>
        <h4>Add a Container View</h4>
            A container is simply a collection of Application Services, 
            CMS Query Views, Server Groups or other Containers to simplify the 
            top-level rollup view in the console.
    <% } else if (filter.equals(OpsviewUtil.TYPES.applicationService.toString())) { %>
        <h4>Add an Application Service View</h4>
            An application service refers to a logical representation of 
            a production application, including it's server list.  Application 
            services are built out and maintained by PAAS.
    <% } else if (filter.equals(OpsviewUtil.TYPES.cmsQuery.toString())) { %>
        <h4>Add a CMS Query View</h4>
            An CMS query view indicates that the server list is retrieved
            using a CMS query.  The query result must have a @resourceId which
            reflects the NodeServer IP or FQDN and optinally include a @label
            for the symbolic name.
    <% } else if (filter.equals(OpsviewUtil.TYPES.serverGroup.toString())) { %>
        <h4>Add a Server Group View</h4>
            An server group is a collection of FQDNs that 
            defines a functional component.  These can be VIPs, load balancers,
            legacy servers etc.  Principally, these are servers not available 
            in CMS as node servers.
    <% } else if (filter.equals(OpsviewUtil.TYPES.zabbixMonitor.toString())) { %>
        <h4>Add a Zabbix Monitor View</h4>
            An zabbix monitor provides L2/L3 monitoring and alerting for various
            IT Services.  The Lumos view collects data from Zabbix for dashboard
            aggregation and display.
    <% } %>
        <br/><br/>
        <table class="table table-condensed"><tbody>
        <tr valign=top><td><b>Display @ Home</b></td>
            <td><input type="checkbox" name="isroot" value="true"></td></tr>
        <% if (filter.equals(OpsviewUtil.TYPES.applicationService.toString())) { %>
            <tr valign=top><td><b>Application ID</b></td>
                <td><input type="text" class="input-xxlarge serviceid" maxlength="250" name="serviceid" value="">
                <div class="suggestions"> </div>
                </td></tr>
        <% } else if (filter.equals(OpsviewUtil.TYPES.cmsQuery.toString())) { %>
            <tr valign=top><td><b>Query</b></td>
                <td><input type="text" class="input-xxlarge" maxlength="250" name="serviceid" value="">
                </td></tr>
        <% } %>
        <tr valign=top><td><b>Name</b></td>
            <td><input id="name" type="text" class="input-xlarge" name="name" maxlength="200" placeholder="Descriptive name, i.e. C3, DNS, Reparo" value=""></td></tr>
        <tr valign=top><td><b>Category</b></td>
            <td><select name="category">
            <% for (OpsviewUtil.CATEGORIES cat : OpsviewUtil.CATEGORIES.values()) { %>
                <option value="<%=cat.toString()%>" <%=(filter.equals(OpsviewUtil.TYPES.zabbixMonitor.toString()) && cat == OpsviewUtil.CATEGORIES.C3) ? "SELECTED" : ""%>><%=cat.toString()%></option>
            <% } %>
            </select></td></tr>
        <tr valign=top><td><b>Service Type</b></td>
            <td><select name="subtype">
            <% for (OpsviewUtil.SUBTYPES os : OpsviewUtil.getSubtypes(filter)) { %>
                <option value="<%=os.toString()%>"><%=os.toString()%></option>
            <% } %>
            </select></td></tr>
        
        <% 
        if (result.getResult() != null) {
            List<Entity> views = result.getResult();
            Collections.sort(views);
        %>
            <tr valign=top><td><b>Dependencies</b></td>
                <td><select name="links" class="multiselect" size="10" multiple="multiple">
                    <% for (Entity e : views) { %>
                        <option value="<%=e.get("id")%>"><%=e.getName()%></option>
                    <% } %>    
                    </select></td></tr>
        <% } %>
        <tr valign=top><td><b>Email</b>
            <a href="#" id="emailPop" rel="popover" data-content="These email recipients will recieve a notification email any time this view alerts." data-original-title="Email"><i class="icon-question-sign"></i></a>
            </td>
            <td><input type="text" class="input-xxlarge" name="email" maxlength="250" value="" placeholder="team-lead@corp.ebay.com, teamdl@corp.ebay.com">
            </td></tr>
        <tr valign=top><td><b>Service URL</b>
            <a href="#" id="surlPop" rel="popover" data-content="The service URL provides a link to the L2/L3 diagnostics pages for the view (i.e. Zabbix)." data-original-title="Service URL"><i class="icon-question-sign"></i></a>
            </td>
            <td><input type="text" class="input-xxlarge" name="serviceurl" maxlength="250" value="" placeholder="zabbix, nagios, health console etc.">
            </td></tr>
        <tr valign=top><td><b>Description</b></td>
            <td><input type="text" class="input-xxlarge" name="description" maxlength="250" value="" placeholder="Please include escalation information for SEC">
            </td></tr>
        <% if (filter.equals(OpsviewUtil.TYPES.zabbixMonitor.toString())) { %>
            <tr valign=top><td><b>Zabbix Server</b></td><td>
            <input type="text" class="input-xlarge" name="fqdn" maxlength="120" value="" placeholder="os-zabbix.vip.phx01.ebayc3.com">
            </td></tr>
            <tr valign=top><td><b>IT Service</b></td><td>
            <input type="text" class="input-xlarge" name="serviceid" maxlength="120" value="" placeholder="Control Plane">
            </td></tr>
        <% } %>
        <% if (filter.equals(OpsviewUtil.TYPES.serverGroup.toString())) { %>
            <tr valign=top><td><b>Servers</b></td><td>
            <input type="text" class="input-xlarge" name="fqdn1" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn2" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            <input type="text" class="input-xlarge" name="fqdn3" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn4" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            <input type="text" class="input-xlarge" name="fqdn5" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn6" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            <input type="text" class="input-xlarge" name="fqdn7" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn8" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            <input type="text" class="input-xlarge" name="fqdn9" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com">
            <input type="text" class="input-xlarge" name="fqdn10" maxlength="120" value="" placeholder="1234-xys.stratus.ebay.com"><br/>
            </td></tr>
        <% } %>
        <% if (!filter.equals(OpsviewUtil.TYPES.container.toString()) &&
            !filter.equals(OpsviewUtil.TYPES.zabbixMonitor.toString())) { %>
            <tr valign=top><td><b>Pool Health</b>
            <a href="#" id="poolPop" rel="popover" data-content="When calculating the health of each instance in the service, these calculations will be used." data-original-title="Pool Health"><i class="icon-question-sign"></i></a>
            </td>
            <td><input type="text" class="input input-small" name="pool_min" maxlength="4" value="" placeholder="Min healthy"> &nbsp;
                Healthy @ <select class="input-small" name="pool_healthy">
                    <option value="100">100%</option>
                    <option value="83">83%</option>
                    <option value="75">75%</option>
                    <option value="66" SELECTED>66%</option>
                    <option value="50">50%</option>
                    <option value="30">30%</option>
                    </select> &nbsp;
                Warning @ <select class="input-small" name="pool_warning">
                    <option value="100">100%</option>
                    <option value="83">83%</option>
                    <option value="75">75%</option>
                    <option value="66">66%</option>
                    <option value="50">50%</option>
                    <option value="40" SELECTED>40%</option>
                    <option value="25">25%</option>
                    <option value="10">10%</option>
                    </select> &nbsp;
                (Alert below warning)
            </td></tr>
            <tr valign=top><td><b>Service Test</b> (optional)
                <a href="#" id="servicePop" rel="popover" data-content="Perform a service test of each server in the view.  The placeholder values reflect the service check performed when RaptorApp is the subtype. Both an HTTP 200 response and, if specified, validation string can be checked." data-original-title="Service Check"><i class="icon-question-sign"></i></a>
                </td>
                <td>
                <select class="input-small" name="http_scheme">
                    <option>http</option>
                    <option>https</option>
                </select> &nbsp;
                <input type="text" class="input-small" name="http_port" maxlength="5" value="" placeholder="8080"><br/>
                <input type="text" class="input-xxlarge" name="http_uri" maxlength="250" value="" placeholder="/admin/v3console/ViewConfigCategoryXml?id=ebay.kernel.ServeTraffic"><br/>
                <input type="text" class="input-xlarge" name="http_validate" maxlength="64" value="" placeholder="TrafficEnabled">
            </td></tr>
        <% } %>
        <% if (!filter.equals(OpsviewUtil.TYPES.zabbixMonitor.toString())) { %>
            <tr valign=top><td><b>VIP Test</b> (optional)
                <a href="#" id="vipPop" rel="popover" data-content="One or more vip endpoints can be checked for availablity.  Both an HTTP 200 response and, if specified, validation string can be checked." data-original-title="VIP Test"><i class="icon-question-sign"></i></a>
                </td>
                <td>
                <input type="text" class="input-xxlarge" name="vip_url1" maxlength="250" value="" placeholder="URL to verify is responsive (HTTP 200), i.e. https://reparo.stratus.ebay.com"><br/>
                <input type="text" class="input-xxlarge" name="vip_url2" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-phx.vip.ebay.com/"><br/>
                <input type="text" class="input-xxlarge" name="vip_url3" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-slc.vip.ebay.com/"><br/>
                <input type="text" class="input-xxlarge" name="vip_url4" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-lvs.vip.ebay.com/"><br/>
                <input type="text" class="input-xxlarge" name="vip_url5" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-lux.vip.ebay.com/"><br/>
                <input type="text" class="input-xxlarge" name="vip_url6" maxlength="250" value="" placeholder="Additional datacenter-specific vip, http://lbms-lux.vip.ebay.com/"><br/>
                <input type="text" class="input-xlarge" name="vip_validate" maxlength="64" value="" placeholder="Optional string response, i.e. ServingTraffic">
                </td></tr>
        <% } %>
        </tbody></table>
        <input class="btn btn-primary" type="submit" value="Add <%=filter%>">
        </form>
    <script type="text/javascript">
        function submitAdd() {
            if ($('#name').val() == '') {
                alert('Please enter a unique descriptive name for the view.');
                return false;
            }
            <% if (filter.equals(OpsviewUtil.TYPES.applicationService.toString()) ||
                filter.equals(OpsviewUtil.TYPES.zabbixMonitor.toString())) { %>
                if ($('#serviceid').val() == '') {
                    alert('Please enter a service ID for the <%=filter%>');
                    return false;
                }
            <% } %>
            var ignoreFields = ["name","email","type","subtype","isroot","ismonitored",
                "serviceid","links","description","data"];
            $('#data').val(JSON.stringify($('#addForm').formJSON(ignoreFields))); 
            return true;
        }
        
        
        var delay = (function(){
    	    var timer = 0;
    	    return function(callback, ms){
    	        clearTimeout (timer);
    	        timer = setTimeout(callback, ms);
    	    };
    	})();
    	
        $("#selectResourceid").live('change', function() {	
        	$("#name").val($('#selectResourceid :selected').val());
        });
        
        
    	$(".serviceid").live('keydown', function() {	
            delay(function(){
                doAppSearch();
            }, 200);
        });
    	
    	function doAppSearch() {		
    	    var q = $('.serviceid').val();
    	    if (q !== undefined && q.length >= 2) {
    	        SS.call('search/typeahead/app:' + q, {}, searchAppCB);
    	    } 
    	}
    	
    	function searchAppCB(ss, method) {
    		if (REPAROUI.hasResult(ss)) {
    			$(".suggestions").show();
        	    var source = $("#searchAppTemplate").html();
        	    var template = Handlebars.compile(source);
        	    $(".suggestions").html(template({ ss:ss, result: ss.JSON.result, results: ss.JSON.result.result }));
        	    $("#sTable").tablesorter();
    		} else {
    			$(".suggestions").hide();
    		}    	    
    	}
    	
    	function populateAppId(appid, name) {
    		$(".serviceid").val(unescape(decodeURI(appid)));
    		$("#name").val(name);
    		$(".suggestions").hide();
    	}
    </script>
<% } %>
</div>

<script id="searchAppTemplate" type="text/x-handlebars-template">
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>App</th><th>Type</th><th>Nugget</th><th>Environment</th>
        <th>COS</th><th>Description</th></tr></thead><tbody>
    {{#results}}
            <tr valign=top>
            <td nowrap><a href="#" onclick="populateAppId('{{appServiceId}}','{{_name}}')">{{_name}}</a></td>
            <td nowrap><span class="label label-inverse">Application</span></td>
            <td>{{nugget}}</td>
            <td>{{environment}}</td>
            <td>{{classOfService}}</td>
            <td>{{architecture}}</td>
        </tr>
    {{/results}}
    </tbody></table>
  </script>
<%@include file="../apifooter.jsp"%>
