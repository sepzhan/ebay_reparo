<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.helpers.ServiceHealth" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity entity = result.getSingle();
    Entity health = entity.getSingleChild("health");
    String hstatus = null;
    if (health != null) {
        hstatus = health.get(StateConstants.HEALTHSTATUS);
        pageContext.setAttribute("health", health);
    }
    pageContext.setAttribute("app", entity);
    pageContext.setAttribute("label", it.getLabel());
%>
    <%@include file="helpers/appheader.jsp"%>
    <div class="span11 box" style="margin:4px">
    	<% if (health != null && health.contains("isSunset")) { %>
    		<div class="box-header alert-error">
            <i class="icon-eye-close"></i>
                Application Service ready for Sunset
        	</div>
        	<div class="box-table">
            	<div class="content-inner">
            		Reason: <%= health.get("sunsetReason")%>
            	</div>
            	<div class="content-inner">
            	Email Contact: <% if (entity.contains(StateConstants.USERID)) { %>
            		<%= entity.get(StateConstants.USERID)%>
 				<% } else if (entity.contains(StateConstants.TEAMDL)) { %>
 					<%= entity.get(StateConstants.TEAMDL)%>
 				<% } else {%>
 					Not found.
 				<% } %>
 				</div>
            </div>
            </br>
    	<% } %>
        <div class="box-header <%=((health == null || "true".equals(health.get(StateConstants.HEALTHY))) ? "alert-success" : "alert-error")%>">
            <i class="icon-heart"></i>
                Application Service is
                <%=((health == null || "true".equals(health.get(StateConstants.HEALTHY))) ? "Healthy" : "Unhealthy")%>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <% if (health != null) { %>
                <tr valign=top><th colspan=4>
                    <% if ("true".equals(health.get(StateConstants.WARNING)) ||
                        (hstatus != null && hstatus.startsWith(ServiceHealth.DOWN_MULTIMANIFEST))) { %>
                        <button class="btn btn-mini btn-warning disabled">
                        <i class="icon-share icon-white"></i></button>
                    <% } else if ("true".equals(health.get(StateConstants.HEALTHY))) { %>
                        <button class="btn btn-mini btn-success disabled">
                        <i class="icon-thumbs-up icon-white"></i></button>
                    <% } else { %>
                        <button class="btn btn-mini btn-danger disabled">
                        <i class="icon-thumbs-down icon-white"></i></button>
                    <% } %>
                    <%=hstatus%>
                </th></tr>
            <% } %>
            <tr valign=top><td><b>Instances</b></td>
                <td align=right>
                    <span class="badge badge-inverse"><%=entity.get(StateConstants.SIZE)%></span> Total<br/>
                    <% if (health != null) { %>
                        <span class="badge badge-success"><%=health.get("ready")%></span> Healthy
                    <%  } %>
                </td>
                <td>
                    <% if (health != null) { %>
                        <span style="background:#AA4643">&nbsp; &nbsp;</span>
                        <b><%=health.get("downLive")%></b> Down/Live<br/>
                        <span style="background:#CC9999">&nbsp; &nbsp;</span>
                        <b><%=health.get("down")%></b> Down/Prep<br/>
                        <span style="background:#9966CC">&nbsp; &nbsp;</span>
                        <b><%=health.get("servicedown")%></b> OutOfService<br/>
                        <span style="background:#F89406">&nbsp; &nbsp;</span>
                        <b><%=health.get("maintenance")%></b> Maintenance<br/>
                    <% } %>
                </td>
                <td>
                    <% if (health != null) { %>
                        <span class="alert-info"><%=health.get("SACHECK")%></span> SACHECK
                    <% } %>
                </td></tr>
            <% if (health != null) { %>
                <tr valign=top><td><b>Datacenters</b></td>
                    <td colspan=3><%=health.get("datacenters")%></td></tr>
                <tr valign=top><td><b>Manifests</b></td>
                    <td colspan=3><%=(health.get("manifests") == null ? ("0".equals(health.get("ready")) ? "No active instances" : "No deploys") : health.get("manifests"))%></td></tr>
                <tr valign=top><td><b>Admin Status</b></td>
                    <td colspan=3><%=health.get("adminstatuses")%></td></tr>
                <% if ("true".equals(health.get("hasC3"))) { %>
                    <tr valign=top style="background-color:#efefef"><td><b>C3 Instances</b></td>
                        <td>
                            <span class="badge badge-inverse"><%=health.get("sizeC3")%></span> Total<br/>
                            <span class="badge badge-success"><%=health.get("readyC3")%></span> Healthy
                        </td>
                        <td colspan=2>
                            <span style="background:#AA4643">&nbsp; &nbsp;</span>
                            <b><%=health.get("downC3")%></b> Down<br/>
                            <span style="background:#9966CC">&nbsp; &nbsp;</span>
                            <b><%=health.get("servicedownC3")%></b> OutOfService<br/>
                            <span style="background:#F89406">&nbsp; &nbsp;</span>
                            <b><%=health.get("maintenanceC3")%></b> Maintenance<br/>
                        </td>
                    </tr>
                <% } %>
            <% } %>
            </table></div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header <%=((health == null || "true".equals(health.get("healthy"))) ? "alert-success" : "alert-error")%>">
            <i class="icon-globe"></i>
                Application Service Topology
        </div>
        <div class="box-table">
            <div class="content-inner topologyContainer">
            <table><tr><td nowrap style="width:150px">
                <b>Web Tier</b> <a id="webTierPop" data-original-title="Web Tier" data-content="Load balancer that handles client requests and provides multi-region load balancing.  It also provides SSL termination and other client protocol interfaces." rel="popover" href="#"><i class="icon-question-sign"></i></a>
            </td><td style="width:100%">
            <% 
            if (entity.getChildren("webTiers") != null) {
                for (Entity webTier : entity.getChildren("webTiers")) {
            %>
                    <div class="span4 thumbnail" style="margin:2px;float:left;text-align:center;background-color: white;">
                    <b><%=webTier.get(StateConstants.FQDN)%></b><br/>
                    <% if (webTier.hasSingleChild("health")) { 
                        Entity whealth = webTier.getSingleChild("health");
                        if ("false".equals(whealth.get(StateConstants.HEALTHY))) {
                    %>
                            <span class="alert-error"><i class="icon-thumbs-down"></i></span>
                        <% } else { %>
                            <span class="alert-success"><i class="icon-thumbs-up"></i></span>
                        <% } %>
                    <% } %>
                    <% if (webTier.contains(StateConstants.PROTOCOL)) { %>
                        <%=webTier.get(StateConstants.PROTOCOL)%>
                        <% if (webTier.contains(StateConstants.PORTMAP)) { %>
                            / <%=webTier.get(StateConstants.PORTMAP)%>
                        <% } %>
                    <% } %>
                    </div>
            <%
                }
            } else {
            %>
                <div>None</div>
            <% } %>
            </td></tr></table>
            <hr/>
            <table><tr><td nowrap style="width:150px">
                <b>App Tier</b> <a id="appTierPop" data-original-title="App Tier" data-content="Load balancer that balances traffic across a local pool of application servers" rel="popover" href="#"><i class="icon-question-sign"></i></a>
            </td><td style="width:100%">
            <% 
            if (entity.getChildren("appTiers") != null) {
                for (Entity appTier : entity.getChildren("appTiers")) {
            %>
                    <div class="span4 thumbnail" style="margin:2px;float:left;text-align:center;background-color: white;">
                    <a target="_blank" href="http://<%=appTier.get(StateConstants.FQDN)%>:8080/admin/v3console/ValidateInternals"><b><%=appTier.get(StateConstants.FQDN)%></b></a>
                    </div>
            <%
                }
            } else {
            %>
                <div>None</div>
            <% } %>
            </td></tr></table>
            </div>
            <div class="content-inner">
            <div style="float:right">
            <div style="font-weight:bold;font-size:14px;margin-bottom:5px;"> Selected Machine: </div>
            <div id="selectedMachine" style="border:1px solid;width:400px;">
            <table>
                <tr valign=top>
                    <td style="width:120px">Machine: </td>
                    <td id="machine"></td>
                </tr>
                <tr valign=top>
                    <% if (health == null || "false".equals(health.get("hasLBStatus"))) { %>
                        <td style="width:120px">AppStatus: </td>
                        <td id="appstatus"></td>
                    <% } else { %>
                        <td style="width:120px">LoadBalancer: </td>
                        <td id="lbstatus"></td>
                    <% } %>
                </tr>
                <tr valign=top>
                    <td style="width:120px">Admin Status: </td>
                    <td id="adminStatus"></td>
                </tr>
                <tr valign=top>
                    <td style="width:120px">Asset Status: </td>
                    <td id="assetStatus"></td>
                </tr>
                <tr valign=top>
                    <td style="width:120px">Manifest: </td>
                    <td id="currentManifest"></td>
                </tr>
            </table>
            </div>
            </div>
            <% for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) { %>
                <b><%=datacenter%></b><div id="heatChart<%=datacenter%>" style="margin-top:2px;">none</div>
            <% } %>
            <br/><br/>
            </div>
        </div>
    </div>
    <div style="clear:both"></div>
<script>
$(function() {
    var data = null;
    var cells = null;
    var totalColLength = 30;

    function createHeatchart(dataCenter) {
        var numRows=totalColLength;
        var numCols=totalColLength;
        var sizeWidth = totalColLength * 20;
        var sizeHeight = totalColLength * 20;

        $("div#heatChart"+dataCenter).html('');
        var heatchart = d3.select("div#heatChart"+dataCenter).append("svg:svg").attr(
                "width", sizeWidth).attr("height", (cells.length * 20));

        heatchart.selectAll("g").data(cells).enter().append("svg:g").selectAll(
                "rect").data(function(d) {
            return d;
        }).enter().append("svg:rect").attr("x", function(d, i) {
            return d.point[0].col * (sizeWidth / numCols);
        }).attr("y", function(d, i) {
            return  d.point[0].row * (sizeHeight / numRows);
        }).attr("width", sizeWidth / numCols).attr("height",
                sizeHeight / numRows).attr("fill", function(d, i) {
            return d.point[0].health;
        }).attr("stroke", "#fff").attr("cell", function(d) {
            return "r" + d.point[0].row + "c" + d.point[0].col;
        }).on("mouseover", function(d) {
            selectCell(this);
            $("#machine").html(REPAROUI.formatGO(d.point[0].fqdn));
            $("#lbstatus").html(REPAROUI.formatVal('lbstatus',d.point[0].lbstatus));
            $("#appstatus").html(REPAROUI.formatVal('appstatus',d.point[0].appstatus));
            $("#assetStatus").html(REPAROUI.formatVal('assetStatus',d.point[0].assetStatus));
            $("#adminStatus").html(REPAROUI.formatVal('adminStatus',d.point[0].adminStatus));
            $("#currentManifest").html(d.point[0].manifest);
        }).on("mouseout", function(d) {
            deselectCell(this);
        }).on("click",function(d){
            window.location.replace('/reparo/serviceInstances/details/'+encodeURIComponent(d.point[0].instanceId));
        });
    }

    function getEmptyCells(length) {
        if (length > totalColLength) {
            colLength = totalColLength;
            rowLength = Math.ceil(length / totalColLength);
        } else {
            colLength = length;
            rowLength = 1;
        }
        var emptyCells = [];
        for (var rowNum = 0; rowNum < rowLength; rowNum++) {
            emptyCells.push([]);
            var row = emptyCells[emptyCells.length - 1];
            if (length > totalColLength && rowNum == rowLength -1) {
                colLength = length - (totalColLength * rowNum);
            }
            for ( var colNum = 0; colNum < colLength; colNum++) {
                row.push({
                    row : length,
                    col : length,
                    point : []
                });
            }

        }
        return emptyCells;
    }

    function getHealthState(adminStatus, assetStatus, lbstatus, appstatus) {
        var icon = 'healthy';
        if (adminStatus != 'NORMAL') {
            return 'maintenance';
        }
        if (lbstatus != '' && lbstatus != undefined) {
            if ((lbstatus.indexOf('=outOfService') >= 0) ||
                (lbstatus.indexOf('=outofservice') >= 0)) {
                return 'outofservice';
            } else if(lbstatus.indexOf('=down') >= 0) {
                if ((assetStatus == 'live') || (assetStatus == 'LIVE')) {
                    return 'downLive';
                }
                return 'down';
            }
        }
        if (appstatus != '' && appstatus != undefined) {
            if (appstatus == 'DOWN') {
                if ((assetStatus == 'live') || (assetStatus == 'LIVE')) {
                    return 'downLive';
                }
                return 'down';
            }
        }
        return "healthy";
    }

    function instancesHeatmap() {
        <% 
        for (String dataCenter : PaasContext.getListProperty("ctx.datacenters")) {
            int dcount = 0;
            if (entity.getChildren("instances") == null) {
                continue;
            }
            for (Entity instance : entity.getChildren("instances")) {
                if (dataCenter.equalsIgnoreCase(instance.get("datacenter"))) {
                    dcount++;
                }
            }
            if (dcount == 0) {
                continue;
            }
        %>
            data = [];
            cells = getEmptyCells(<%=dcount%>);
            var x, y, col, row,colCount = 0, rowCount = 0;
            <% 
            for (Entity instance : entity.getChildren("instances")) { 
                if (!dataCenter.equalsIgnoreCase(instance.get("datacenter"))) {
                    continue;
                }
            %>
                var adminStatus = '<%=instance.get(StateConstants.ADMIN_STATUS)%>';
                var assetStatus = '<%=instance.get(StateConstants.ASSET_STATUS)%>';
                var lbstatus = '<%=instance.get(StateConstants.LBSTATUS)%>';
                var appstatus = '<%=instance.get(StateConstants.APPSTATUS)%>';
                var temp = getHealthState(adminStatus, assetStatus, lbstatus, appstatus);
                var healthValue;
                var healthString;
                switch ($.trim(temp)) {
                case 'healthy':
                    healthValue = '#89A54E';
                    healthString = 'healthy';
                    break;
                case 'maintenance':
                    healthValue = '#F89406';
                    healthString = 'maintenance';
                    break;
                case 'outofservice':
                    healthValue = '#9966CC';
                    healthString = 'outofservice';
                    break;
                case 'downLive':
                    healthValue = '#AA4643';
                    healthString = 'down';
                    break;
                case 'down': 
                    healthValue = '#CC9999';
                    healthString = 'down';
                    break;
                default:
                    healthValue = '#7F7F7F';
                    healthString = 'fatal';
                }
                data.push({
                    col : colCount,
                    row : rowCount,
                    cell : cells[rowCount][colCount],
                    health : healthValue,
                    fqdn : '<%=instance.get(StateConstants.FQDN)%>',
                    lbstatus : lbstatus,
                    appstatus : appstatus,
                    assetStatus : assetStatus,
                    runsOn : '<%=instance.get(StateConstants.IP)%>',
                    manifest: '<%=StringUtils.defaultString(instance.get(StateConstants.ACTIVE_MANIFEST_CUR))%>',
                    adminStatus : adminStatus,
                    healthStr : healthString,
                    instanceId : '<%=instance.getName()%>'
                });
                cells[rowCount][colCount].point.push(data[data.length - 1]);
                colCount += 1;
                if(colCount >= totalColLength){
                    colCount = 0;
                    rowCount += 1;
                }
            <% } %>
            createHeatchart('<%=dataCenter%>');
        <% } %>
    }

    function selectCell(cell) {
        d3.select(cell).attr("stroke", "#f00").attr("stroke-width", 3);
    }

    function deselectCell(cell) {
        d3.select(cell).attr("stroke", "#fff").attr("stroke-width", 1);
    };

    instancesHeatmap();
});
</script>
<% 
}
%>
<%@include file="../apifooter.jsp"%>
