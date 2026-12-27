<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.db.DBManager" %>
<%@page import="com.ebay.cloud.reparo.db.mongo.MongoDaoManager" %>
<%@include file="../header.jsp"%>
<script src="/js/<%=PaasContext.getBuildId()%>/nav.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.json-2.3.min.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/d3.v3.min.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery-ui.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.scrollTo-1.4.2-min.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.tablesorter.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.uitablefilter.js" type="text/javascript"></script>
<div class="container-fluid">
    <div class="row" >
        <div class="span2" id="adminnav">
            <div style="padding: 8px 0;">
                <div class="well" style="padding: 8px 0;">
                <ul class="nav nav-list">
                <li><a href="index.jsp"><i class="icon-chevron-right" style="float:right"></i>Admin</a></li>
                <li><a href="properties.jsp"><i class="icon-chevron-right" style="float:right"></i>Properties</a></li>
                <li><a href="threads.jsp"><i class="icon-chevron-right" style="float:right"></i>Threads</a></li>
                <li><a href="connectivity.jsp"><i class="icon-chevron-right" style="float:right"></i>Connectivity</a></li>
                <li><a href="firewall.jsp"><i class="icon-chevron-right" style="float:right"></i>Firewalls</a></li>
                <% if (DBManager.getInstance().isEnabled()) { %>
                    <li><a href="db.jsp"><i class="icon-chevron-right" style="float:right"></i>Database</a></li>
                <% } %>
                <li><a href="scheduler.jsp"><i class="icon-chevron-right" style="float:right"></i>Scheduler</a></li>
                <li><a href="caches.jsp"><i class="icon-chevron-right" style="float:right"></i>Caches</a></li>
                <li><a href="indexes.jsp"><i class="icon-chevron-right" style="float:right"></i>Indexes</a></li>
                <li><a href="kafka.jsp"><i class="icon-chevron-right" style="float:right"></i>Kafka</a></li>
                <li><a href="cluster.jsp"><i class="icon-chevron-right" style="float:right"></i>Cluster</a></li>
<!--            <li><a href="peers.jsp"><i class="icon-chevron-right" style="float:right"></i>Peers</a></li> -->                <li><a href="grepall.jsp"><i class="icon-chevron-right" style="float:right"></i>Log</a></li>
                <li><a href="catalina.jsp"><i class="icon-chevron-right" style="float:right"></i>Tomcat Log</a></li>
                <li><a href="cron.jsp"><i class="icon-chevron-right" style="float:right"></i>Cron</a></li>
                <li><a href="timers.jsp"><i class="icon-chevron-right" style="float:right"></i>Timers</a></li>
                <li><a href="counters.jsp"><i class="icon-chevron-right" style="float:right"></i>Counters</a></li>
                <li><a href="spc.jsp"><i class="icon-chevron-right" style="float:right"></i>SPC Monitor</a></li>
                </ul>
                </div>
            </div>
        </div>
        <div class="span10">
