<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.monitors.MonitorConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="opsview" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity entity = result.getSingle();
    Entity status = entity.hasSingleChild("status") ? entity.getSingleChild("status") : null;
    List<Entity> instances = status != null ? status.getChildren("instances") : null;
    List<Entity> links = entity.getChildren("links");
    List<String> metrics = new ArrayList<String>();
    if (status != null) {
        for (String key: status.getKeys()) {
            if (key.startsWith(MonitorConstants.METRIC)) {
                metrics.add(key);
            }
        }
        Collections.sort(metrics);
    }
    pageContext.setAttribute("view", entity);
    pageContext.setAttribute("messages", entity.getChildren("messages"));
%>
    <div class="span11">
    <%@include file="helpers/viewheader.jsp"%>
    </div>
    <br style="clear:both"/>
    <span style="float:right"><small><i>View owner <%=entity.get("owner")%> [<%=entity.get("created")%>]</i></small></span>
    <br style="clear:both"/>
    <table id="mTable" class="table table-condensed table-nonfluid"><tbody>
    <tr><td nowrap><b>Monitoring</b></td><td>
        <i class="icon-bell"></i> 
        <% if ("true".equals(entity.get("monitored"))) { %>
            <span class="alert-success">enabled</span> &nbsp; &nbsp; &nbsp;
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <small>(<a href="/reparo/opsview/monitoring/<%=entity.get("id")%>/<%=ServletUtils.urlEncode(entity.getName())%>?enable=false">disable monitoring</a>)</small>
            <% } %>
        <% } else { %>
            <span class="alert-error">disabled</span> &nbsp; &nbsp; &nbsp;
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                <small>(<a href="/reparo/opsview/monitoring/<%=entity.get("id")%>/<%=ServletUtils.urlEncode(entity.getName())%>?enable=true">enable monitoring</a>)</small>
            <% } %>
        <% } %>
        </td></tr>
    <tr><td nowrap><b>View</b></td><td>
        <b><%=entity.get("subtype")%></b>: 
        <%=StringUtils.defaultString(entity.get("description"), "<i>no description</i>")%>
        </td></tr>
    <tr><td nowrap><b>Alert Email</b></td><td>
        <%=StringUtils.defaultString(entity.get("email"))%>
        </td></tr>
    <tr><td nowrap><b>L2/L3 Service URL</b></td><td>
        <% if (!StringUtils.isBlank(entity.get("serviceurl"))) { %>
            <a target=_blank href="<%=entity.get("serviceurl")%>"><%=entity.get("serviceurl")%></a>
        <% } %>
        </td></tr>
    <% if (!StringUtils.isBlank(entity.get(StateConstants.CONTACT))) { %>
        <tr><td nowrap><b>Team Contact</b></td><td>
            <i class="icon-user"></i> <%=entity.get(StateConstants.CONTACT)%> &nbsp;
            <i class="icon-headphones"></i> <%=entity.get(StateConstants.CONTACTNUMBER)%>
            <% if (entity.contains(StateConstants.TEAMDL)) { %>
                &nbsp; <i class="icon-envelope"></i><%=ServletUtils.formatEmail(entity.get(StateConstants.TEAMDL))%></a>
            <% } %>
        </td></tr>
    <% } else if (!StringUtils.isBlank(entity.get(StateConstants.USERID))) {%>
        <tr><td nowrap><b>Team Contact</b></td><td>
            <i class="icon-user"></i><%=entity.get(StateConstants.USERID)%> &nbsp;
        </td></tr>
    <% } %>
    <% if (!StringUtils.isBlank(entity.get(StateConstants.ESCALATION))) { %>
        <tr><td nowrap><b>Escalation Contact</b></td><td>
            <i class="icon-user"></i> <%=entity.get(StateConstants.ESCALATION)%> &nbsp;
            <i class="icon-headphones"></i> <%=entity.get(StateConstants.ESCALATIONNUMBER)%>
        </td></tr>
    <% } %>
    <% if (!StringUtils.isBlank(entity.get(StateConstants.ACCOUNT_LABEL))) { %>
        <tr><td nowrap><b>Account</b></td><td>
            <i class="icon-user"></i> <%=entity.get(StateConstants.ACCOUNT_LABEL)%> &nbsp;
            <i class="icon-envelope"></i> <%=ServletUtils.formatEmail(entity.get(StateConstants.ACCOUNT_DL))%>
        </td></tr>
    <% } %>
    <% if (!StringUtils.isBlank(entity.get(StateConstants.NUGGET))) { %>
        <tr><td nowrap><b>Nugget</b>
            <a href="#" id="nuggetPop" rel="popover" data-content="The nugget uniquely identifies the application service being deployed and corresponds with the deliverable utilized by CAL and the identity service." data-original-title="Nugget"><i class="icon-question-sign"></i></a>
        </td><td><%=entity.get(StateConstants.NUGGET)%></td></tr>
    <% } %>
    <% if (!StringUtils.isBlank(entity.get(StateConstants.ARCHITECTURE))) { %>
        <tr><td nowrap><b>Architecture</b>
            <a href="#" id="archPop" rel="popover" data-content="The architecture identifies the framework used to build the deployed applications and most importantly, the Traffic Check URI utilized to determine if the application is up and running." data-original-title="Architecture"><i class="icon-question-sign"></i></a>
            </td><td><%=entity.get(StateConstants.ARCHITECTURE)%></td></tr>
    <% } %>
    <% if (links != null) { %>
        <tr valign=top><td><b>Dependencies</b></td><td>
        <% for (Entity link : links) { %>
            <span class="label <%=OpsviewUtil.getLabel(link.get(MonitorConstants.HEALTH_STATE), link.get(MonitorConstants.LINK_STATE))%>"><%=link.get(MonitorConstants.HEALTH_STATE)%></span>
            <a href="/reparo/opsview/details/<%=link.get("id")%>/<%=ServletUtils.urlEncode(link.getName())%>"><%=link.getName()%></a>
            <%=StringUtils.defaultString(link.get(MonitorConstants.HEALTH))%><br/>
        <% } %>
        </td></tr>
    <% } %>

    <% if (metrics.size() > 0) { %>
        <% 
        for (String metric : metrics) { 
            String val = status.get(metric);
        %>
            <tr valign=top><td><b><%=metric.substring(MonitorConstants.METRIC.length())%></b></td>
            <td>
            <% if (OpsviewUtil.HEALTH.Outage.toString().equals(val) ||
                OpsviewUtil.HEALTH.Alert.toString().equals(val) ||
                OpsviewUtil.HEALTH.Healthy.toString().equals(val) ||
                OpsviewUtil.HEALTH.Warning.toString().equals(val)) { %>
                <span class="label <%=OpsviewUtil.getLabel(val, null)%>"><%=val%></span>
            <% } else { %>
                <%=val%>
            <% } %>
            </td></tr>
        <% } %>
    <% } %>
    </tbody></table>

    <% if (instances != null) { %>
        <br style="clear:both"/>
        <div class="content-inner">
        <div style="float:right">
        <div style="font-weight:bold;font-size:14px;margin-bottom:5px;"> Selected: </div>
        <div id="selectedMachine" style="border:1px solid;width:400px;">
        <table>
            <tr valign=top>
                <td style="width:120px">Machine: </td>
                <td id="machine"></td>
            </tr>
            <tr valign=top>
                <td style="width:120px">Ping: </td>
                <td id="pingstatus"></td>
            </tr>
            <tr valign=top>
                <td style="width:120px">Service: </td>
                <td id="servicestatus"></td>
            </tr>
            <% if (OpsviewUtil.TYPES.applicationService.toString().equals(entity.getType())) { %>
                <tr valign=top>
                    <td style="width:120px">LoadBalancer: </td>
                    <td id="lbstatus"></td>
                </tr>
                <tr valign=top>
                    <td style="width:120px">Admin Status: </td>
                    <td id="adminStatus"></td>
                </tr>
                <tr valign=top>
                    <td style="width:120px">Manifest: </td>
                    <td id="currentManifest"></td>
                </tr>
            <% } %>
        </table>
        </div>
        </div>
        <b>Servers</b><br/>
        <div id="heatChart" style="margin-top:10px;">none</div>
        <br/><br/>
        </div>
        <script>
        $(function() {
            var data = null;
            var cells = null;
            var totalColLength = 30;

            function createHeatchart() {
                var numRows=totalColLength;
                var numCols=totalColLength;
                var sizeWidth = totalColLength * 20;
                var sizeHeight = totalColLength * 20;

                $("div#heatChart").html('');
                var heatchart = d3.select("div#heatChart").append("svg:svg").attr(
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
                    $("#pingstatus").html(REPAROUI.formatVal('pingstatus',d.point[0].pingstatus));
                    $("#servicestatus").html(REPAROUI.formatVal('servicestatus',d.point[0].servicestatus));
                    $("#adminStatus").html(REPAROUI.formatVal('adminStatus',d.point[0].adminStatus));
                    $("#currentManifest").html(d.point[0].manifest);
                }).on("mouseout", function(d) {
                    deselectCell(this);
                }).on("click",function(d){
                    window.location.replace('/reparo/go/'+encodeURIComponent(d.point[0].fqdn));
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

            function instancesHeatmap() {
                data = [];
                cells = getEmptyCells(<%=instances.size()%>);
                var x, y, col, row,colCount = 0, rowCount = 0;
                <% for (Entity instance : instances) { %>
                    <% if (StringUtils.isBlank(instance.get(StateConstants.FQDN))) { %>
                        var fqdn = '<%=instance.get(StateConstants.IPADDRESS)%>';
                    <%  } else { %>
                        var fqdn = '<%=instance.get(StateConstants.FQDN)%>';
                    <%  } %>
                    var adminStatus = '<%=instance.get(StateConstants.ADMIN_STATUS)%>';
                    var lbstatus = '<%=instance.get(StateConstants.LBSTATUS)%>';
                    var pingstatus = '<%=instance.get(StateConstants.PINGSTATUS)%>';
                    <% if (!StringUtils.isBlank(instance.get(StateConstants.SERVICESTATUS))) { %>
                        var servicestatus = '<%=instance.get(StateConstants.SERVICESTATUS)%>';
                    <% } else if (!StringUtils.isBlank(instance.get("switchLabel"))) { %>
                        var servicestatus = '<%=instance.get("switchLabel")%>';
                    <% } else { %>
                        var servicestatus = 'n/a';
                    <% } %>
                    <% if (!StringUtils.isBlank(instance.get(StateConstants.ACTIVE_MANIFEST_CUR))) { %>
                        var manifest = '<%=instance.get(StateConstants.ACTIVE_MANIFEST_CUR)%>';
                    <% } else { %>
                        var manifest = 'n/a';
                    <% } %>
                    var healthStatus = '<%=instance.get(StateConstants.STATUS)%>';
                    var healthColor;
                    switch (healthStatus) {
                    case 'OK':
                        healthColor = '#89A54E';
                        break;
                    case 'WARNING':
                        healthColor = '#F89406';
                        break;
                    case 'DOWN':
                    default:
                        healthColor = '#AA4643';
                        break;
                    }
                    data.push({
                        col : colCount,
                        row : rowCount,
                        cell : cells[rowCount][colCount],
                        health : healthColor,
                        fqdn : fqdn,
                        lbstatus : lbstatus,
                        pingstatus : pingstatus,
                        servicestatus : servicestatus,
                        manifest: manifest,
                        adminStatus : adminStatus,
                        healthStr : healthStatus,
                        instanceId : '<%=instance.getName()%>'
                    });
                    cells[rowCount][colCount].point.push(data[data.length - 1]);
                    colCount += 1;
                    if(colCount >= totalColLength){
                        colCount = 0;
                        rowCount += 1;
                    }
                <% } %>
                createHeatchart();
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
    <% } %>
    <% if (!OpsviewUtil.TYPES.zabbixMonitor.toString().equals(entity.getType())) { %>
        <%@include file="helpers/viewdefn.jsp"%>
    <% } %>
    <%@include file="helpers/activity.jsp"%>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
