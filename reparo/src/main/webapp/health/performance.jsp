<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.PaasStatus" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.peers.PeersManager" %>
<%@page import="com.ebay.cloud.reparo.api.data.XStreamReader" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@page import="org.apache.commons.lang.time.DurationFormatUtils" %>
<%@page import="java.util.*"%>
<%@include file="../header.jsp"%>
<div class="container-fluid">
  <%@include file="../notify.jsp"%>
  <h2>Performance Metrics</h2>
<% 
PeersManager peersManager = PeersManager.getInstance();
List<String> peers = peersManager.getActivePeers();
String urlpath = (request.isSecure() ? "https://" : "http://") + PaasContext.getFQDN() + 
    ":" + request.getServerPort();
Entity report = new Entity(Entity.REPORTS_SERVICE, "performancereport", "*");
if (peers != null) { 
    for (String peer : peers) {
        try {
            String url = "http://" + peer + ":8080/reparo/status/performance";
            String result = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null,null,
                null, null, NetworkUtil.CHECK_TIMEOUT, true);
            if (!StringUtils.isBlank(result)) {
                EntityResponse resp = (EntityResponse)XStreamReader.fromJSON(EntityResponse.class,
                    result);
                if (resp.getStatus().getStatusCode() == PaasStatus.OK) {
                    EntityResult r = resp.getResult();
                    Entity e = r.getSingle();
                    for (String key : e.getKeys()) {
                        if (key.endsWith(".MSEC")) {
                            continue;
                        }

                        long total = Long.parseLong(e.get(key));
                        if (report.contains(key)) {
                            total += Long.parseLong(report.get(key));
                        }
                        report.set(key, Long.toString(total));

                        if (e.contains(key + ".MSEC")) {
                            long msec = Long.parseLong(e.get(key + ".MSEC"));
                            if (report.contains(key + ".MSEC")) {
                                msec += Long.parseLong(report.get(key + ".MSEC"));
                            }
                            report.set(key + ".MSEC", Long.toString(msec));
                        }
                    }
                }
            }
        } catch (Exception ex) {
            //ignore
        }
    }

    if (!report.contains("API.Failures")) {
        report.set("API.Failures", "0");
    }

    for (String key : report.getKeys()) {
        if (key.endsWith(".MSEC")) {
            continue;
        }
        try {
            if (report.contains(key + ".MSEC")) {
                report.set(key + ".Duration", 
                    DurationFormatUtils.formatDurationHMS(
                        Long.parseLong(report.get(key + ".MSEC")) /
                        Long.parseLong(report.get(key))));
            }
        } catch (Exception e) {
            //ignore
        }
    }
}
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-file"></i> Performance Report for <%=DateUtil.today()%>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th><th>Calls</th><th>Avg. Duration</th></tr>
            <% 
            TreeSet<String> keys = new TreeSet<String>(report.getKeys());
            for (String key : keys) {
                if (key.endsWith(".MSEC") || 
                    key.endsWith(".Duration")) {
                    continue;
                }
            %>
                <tr><td><b><%=key%></b></td>
                    <td><%=report.get(key)%></td>
                    <td><%=StringUtils.defaultString(report.get(key + ".Duration"))%></td></tr>
            <% } %>
            </table>
            <small>Note: Performance metrics are aggregated across all peers
                [<%=(peers != null ? peers.size() : "n/a")%>]:
                <%=StringUtils.join(peers, ",")%></small><br/>
            </div>
        </div>
    </div>
<%@include file="../footer.jsp"%>
</div>
</body>
</html>
