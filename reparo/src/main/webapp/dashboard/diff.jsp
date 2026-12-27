<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.test.CMSUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null || result.getTotalNum() != 1) {
%>
    <b>Object not found in either CMS or ODB.</b>
<% 
} else {
    Entity metadata = result.getMetadata();
    Entity diff = result.getSingle();
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            ODB <i class="icon-retweet"></i> CMS DIFF <%=it.getId()%> <%=it.getLabel()%>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed"><tbody>
            <% if (!"*".equals(it.getLabel())) { %>
                <tr valign=top><td nowrap>Browse</td><td>
                    <a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=it.getLabel()%>">CMS</a>
                    &nbsp; 
                    <a target=_blank href="<%=PaasContext.getProperty("odb.rest.uri")%>/search.do?query=<%=it.getLabel()%>">ODB</a>
                </td></tr>
            <% } %>
            <% if (metadata != null) { %>
                <% for (String key : new TreeSet<String>(metadata.getKeys())) { %>
                    <tr valign=top><td nowrap><%=key%></td><td style="max-width:700px;word-wrap:break-word">
                        <% if ("CMS-Query".equals(key)) { %>
                            <a target=_blank href="<%=PaasContext.getProperty("cms.uri")%>/repositories/<%=PaasContext.getProperty("cms.repo")%>/branches/<%=PaasContext.getProperty("cms.branch")%>/query/<%=ServletUtils.urlEncode(metadata.get(key))%>"><%=metadata.get(key)%></a>
                        <% } else if ("ODB-Query".equals(key)) { %>
                            <a target=_blank href="<%=metadata.get(key)%>"><%=metadata.get(key)%></a>
                        <% } else { %>
                            <%=metadata.get(key)%>
                        <% } %>
                    </td></tr>
                <% } %>
            <% } %>
            </tbody></table>
            <% if (diff.hasSingleChild("odb")) {
                Entity odb = diff.getSingleChild("odb");
                Entity cms = diff.hasSingleChild("cms") ? diff.getSingleChild("cms") : null;
            %>
                <table id="dTable" class="tablesorter table table-bordered table-condensed">
                <thead><tr><th></th><th>Attribute</th><th>ODB</th><th>CMS</th></tr></thead>
                <tbody>
                <tr <%=(odb.getName().equals(cms.getName()) ? "" : "class='alert-error'")%> valign=top>
                <td>0</td><td nowrap><b>_name</b></td>
                <td style="max-width:400px;word-wrap:break-word"><%=odb.getName()%></td>
                <td style="max-width:400px;word-wrap:break-word"><%=cms.getName()%></td></tr>
                <% 
                int row = 0;
                for (String key : odb.getKeys()) {
                    // Ignore odb-specific keys
                    if (key.equals(StateConstants.ACCOUNT_ODB_ID) ||
                        key.equals(StateConstants.LAST_MODIFIED) ||
                        key.equals(StateConstants.STATUS_DATE) ||
                        key.equals(StateConstants.ACTIVE_MANIFEST_DATE) ||
                        key.equals(StateConstants.CREATED) ||
                        key.equals(StateConstants.MODIFIED) ||
                        key.equals(StateConstants.UPDATED)) {
                        continue;
                    }

                    row++;
                    boolean rowdiff = false;
                    String odbval = odb.get(key);
                    if (StateConstants.ENVIRONMENT_ID.equals(key)) {
                        odbval = StateServerUtil.getCMSId(odbval);
                    } else if (StateConstants.ADMINSTATUS.equals(key) &&
                        "ServingTraffic".equals(odbval)) {
                        odbval = "Healthy";
                    }
                    String cmsval = (cms != null) ? cms.get(key) : null;
                    // Map Vpool labels to VCluster for CMS
                    if (key.startsWith("vpool-") && cms != null && cmsval == null) {
                        cmsval = cms.get("vcluster-" + key.substring(6));
                    }
                    if (StateConstants.RESOURCECAPABILITY.equals(key)) {
                        if (!StringUtils.isBlank(cmsval)) {
                            cmsval = cmsval.replace('"', '\'');
                        }
                        if (!StringUtils.isBlank(odbval)) {
                            odbval = odbval.replace('"', '\'');
                        }
                    }
                    if (StringUtils.isBlank(odbval)) {
                        rowdiff = !StringUtils.isBlank(cmsval);
                    } else if (StringUtils.isBlank(cmsval)) {
                        rowdiff = true;
                    } else {
                        rowdiff = !odbval.trim().equalsIgnoreCase(cmsval.trim());
                    }
                %>
                    <tr <%=(rowdiff ? "class='alert-error'" : "")%> valign=top>
                    <td><%=row%></td><td nowrap><b><%=key%></b></td>
                    <td style="max-width:400px;word-wrap:break-word"><%=StringUtils.defaultString(odbval)%></td>
                    <td style="max-width:400px;word-wrap:break-word"><%=StringUtils.defaultString(cmsval)%></td></tr>
                <% } %>
                </tbody></table>
                <% if (odb.hasChildren()) {
                    Map<String, Entity> odbmap = CMSUtil.buildMap(odb.getChildren());
                    Map<String, Entity> cmsmap = CMSUtil.buildMap(cms.getChildren());
                %>
                    <h5>ODB child data</h5>
                    <table id="dTable" class="tablesorter table table-bordered table-condensed">
                    <thead><tr><th></th><th>Key</th><th>Attribute</th><th>Type</th>
                        <th>Differences</th></tr></thead>
                    <tbody>
                    <% 
                    row = 0;
                    for (Map.Entry<String, Entity> oentry : odbmap.entrySet()) {
                        Entity centity = oentry.getValue();
                        row++;
                        StringBuilder alert = new StringBuilder();
                        Entity dentity = cmsmap.get(oentry.getKey());
                        if (dentity == null) {
                            alert.append("<b>CMS entity '" + 
                                centity.getType() + "/" + oentry.getKey() + 
                                "' not found!</b>");
                        } else {
                            for (String key : centity.getKeys()) {
                                boolean attrdiff = false;
                                String odbval = centity.get(key);
                                String cmsval = dentity.get(key);

                                if (StringUtils.isBlank(odbval)) {
                                    attrdiff = !StringUtils.isBlank(cmsval);
                                } else if (StringUtils.isBlank(cmsval)) {
                                    attrdiff = true;
                                } else {
                                    attrdiff = !odbval.trim().equalsIgnoreCase(cmsval.trim());
                                }
                                if (attrdiff) {
                                    if (alert.length() > 0) {
                                        alert.append(", ");
                                    }
                                    alert.append(key);
                                }
                            }
                        }
                        %>
                        <tr <%=(dentity == null ? "class='alert-info'" : alert.length() > 0 ? "class='alert-error'" : "")%> valign=top>
                        <td><%=row%></td>
                        <td nowrap><%=oentry.getKey()%></td> 
                        <td nowrap><%=centity.getName()%></td> 
                        <td nowrap><%=centity.getType()%></td> 
                        <td><%=alert.toString()%></td></tr>
                    <% } %>
                    </tbody></table>

                    <script type="text/javascript">
                        $.tablesorter.addWidget({
                            id: "indexCol",
                            // format is called when the on init and when a sorting has finished
                            format: function(table) {
                                // loop all tr elements and set the value for the first column
                                for(var i=0; i <= table.tBodies[0].rows.length; i++) {
                                    $("tbody tr:eq(" + (i - 1) + ") td:first",table).html(i);
                                }
                            }
                        });
                        $("#dTable").tablesorter({sortList: [[1,0]], widgets: ['indexCol']});
                    </script>
                <% } %>
            <% } else if (diff.getChildren("odb") != null) {
                List<Entity> odb = diff.getChildren("odb");
                List<Entity> cms = (diff.getChildren("cms") != null) ? diff.getChildren("cms") : null;
                Map<String, Entity> odbmap = CMSUtil.buildMap(odb);
                Map<String, Entity> cmsmap = CMSUtil.buildMap(cms);
            %>
                <b>ODB: <%=odb.size()%>, CMS <%=cmsmap.size()%></b><br/>
                <table id="dTable" class="tablesorter table table-bordered table-condensed">
                <thead><tr><th></th><th>Entity</th><th>Browse</th><th>Differences</th></tr></thead>
                <tbody>
                <% 
                int row = 0;
                for (Entity sentity : odb) {
                    row++;
                    String name = sentity.getName();
                    StringBuilder alert = new StringBuilder();
                    Entity dentity = cmsmap.get(name);
                    if (dentity == null) {
                        alert.append("<b>CMS entity '" + name + "' not found!</b>");
                    } else {
                        // Remove from map for second eval
                        cmsmap.remove(name);
                        for (String key : sentity.getKeys()) {
                            // Ignore odb-specific keys
                            if (key.equals(StateConstants.LAST_MODIFIED) ||
                                key.equals(StateConstants.STATUS_DATE) ||
                                key.equals(StateConstants.ACTIVE_MANIFEST_DATE) ||
                                key.equals(StateConstants.CREATED) ||
                                key.equals(StateConstants.MODIFIED) ||
                                key.equals(StateConstants.UPDATED)) {
                                continue;
                            }
                            boolean attrdiff = false;
                            String odbval = sentity.get(key);
                            if (StateConstants.ENVIRONMENT_ID.equals(key)) {
                                odbval = StateServerUtil.getCMSId(odbval);
                            } else if (StateConstants.ADMINSTATUS.equals(key) &&
                                "ServingTraffic".equals(odbval)) {
                                odbval = "Healthy";
                            }

                            String cmsval = dentity.get(key);

                            // Map Vpool labels to VCluster for CMS
                            if (key.startsWith("vpool-") && cmsval == null) {
                                cmsval = dentity.get("vcluster-" + key.substring(6));
                            }
                            if (StateConstants.RESOURCECAPABILITY.equals(key)) {
                                if (!StringUtils.isBlank(cmsval)) {
                                    cmsval = cmsval.replace('"', '\'');
                                }
                                if (!StringUtils.isBlank(odbval)) {
                                    odbval = odbval.replace('"', '\'');
                                }
                            }

                            if (StringUtils.isBlank(odbval)) {
                                attrdiff = !StringUtils.isBlank(cmsval);
                            } else if (StringUtils.isBlank(cmsval)) {
                                attrdiff = true;
                            } else {
                                attrdiff = !odbval.trim().equalsIgnoreCase(cmsval.trim());
                            }
                            if (attrdiff) {
                                if (alert.length() > 0) {
                                    alert.append(", ");
                                }
                                alert.append(key);
                            }
                        }
                    }
                %>
                    <tr <%=(dentity == null ? "class='alert-info'" : alert.length() > 0 ? "class='alert-error'" : "")%> valign=top>
                    <td><%=row%></td><td nowrap>
                        <% if ("Racks".equals(it.getId())) { %>
                            <a href="/reparo/racks/<%=sentity.getName()%>"><%=sentity.getName()%></a>
                        <% } else if ("Assets".equals(it.getId()) || "Chassis".equals(it.getId())) { %>
                            <a href="/reparo/assets/<%=it.getLabel()%>/<%=sentity.getName()%>"><%=sentity.getName()%></a>
                        <% } else if ("VMs".equals(it.getId())) { %>
                            <a href="/reparo/servers/<%=sentity.getName()%>"><%=sentity.getName()%></a>
                        <% } else { %>
                            <b><%=name%></b>
                        <% } %>
                    </td><td nowrap>
                    <a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=name%>">CMS</a>
                    &nbsp;
                    <a target=_blank href="<%=PaasContext.getProperty("odb.rest.uri")%>/search.do?query=<%=sentity.getName()%>">ODB</a>
                    &nbsp;
                    </td><td><%=alert.toString()%></td></tr>
                <%
                }
                for (Entity sentity : cmsmap.values()) {
                    String name = StateServerUtil.getCMSId(sentity.getName());
                    if (!odbmap.containsKey(sentity.getName())) {
                        row++;
                %>
                        <tr style='background:#DDDD00' valign=top>
                        <td><%=row%></td><td nowrap>
                            <% if ("Racks".equals(it.getId())) { %>
                                <a href="/reparo/racks/<%=sentity.getName()%>"><%=sentity.getName()%></a>
                            <% } else if ("Assets".equals(it.getId()) || "Chassis".equals(it.getId())) { %>
                                <a href="/reparo/assets/<%=it.getLabel()%>/<%=sentity.getName()%>"><%=sentity.getName()%></a>
                            <% } else if ("VMs".equals(it.getId())) { %>
                                <a href="/reparo/servers/<%=sentity.getName()%>"><%=sentity.getName()%></a>
                            <% } else { %>
                                <b><%=name%></b>
                            <% } %>
                        </td><td nowrap>
                        <a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=name%>">CMS</a>
                        &nbsp;
                        <a target=_blank href="<%=PaasContext.getProperty("odb.rest.uri")%>/search.do?query=<%=sentity.getName()%>">ODB</a>
                        &nbsp;
                        </td><td><b>ODB entity '<%=name%>' not found!</b></td></tr>
                <%
                    }
                }
                %>
                </tbody></table>
            <% } %>
            </div>
        </div>
    </div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
