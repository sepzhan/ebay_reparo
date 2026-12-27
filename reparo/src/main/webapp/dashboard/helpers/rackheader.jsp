<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%
if (pageContext.getAttribute("rack") != null) {
    Entity hrack = (Entity)pageContext.getAttribute("rack");
    if (hrack.contains(StateConstants.TICKET)) {
        pageContext.setAttribute("ticket", hrack.get(StateConstants.TICKET));
    }
    boolean stratusrack = Validator.isStratusRack(hrack.get(StateConstants.OWNER)) &&
        !StateServerUtil.isRackBlacklisted(hrack.getName());
    boolean supportedaz = Validator.supportedAvailabilityZone(hrack.getName(),
    		StateServer.getInstance().getAllAvailabilityZones());
    pageContext.setAttribute("tickets", hrack.getChildren("tickets"));
    String rstatus = hrack.contains(StateConstants.ADMINSTATUS) ?
        hrack.get(StateConstants.ADMINSTATUS) : hrack.get(StateConstants.HEALTH_STATE);
%>
    <div class="span11 thumbnail" style="margin:4px">
        <h4 style="display:inline"><%=hrack.getName()%></h4>
            <% if (hrack.contains(StateConstants.TICKET)) { %>
                <%@include file="ticket.jsp"%>
            <% } %>
            <span style="float:right">
            <script type="text/javascript">
            document.write(writeFeedBox("<%=hrack.getName()%>", false));
            document.write(writeSaveBox("rack:<%=hrack.getName()%>"));
            </script>
            </span>
            <%@include file="rackcog.jsp"%>
            &nbsp;
            <% if ("ServingTraffic".equalsIgnoreCase(rstatus) ||
                "Healthy".equalsIgnoreCase(rstatus) ||
                "NORMAL".equalsIgnoreCase(rstatus)) { %>
                <span class="alert-success">Healthy</span>
            <% } else { %>
                <span class="alert-error"><%=rstatus%></span>
            <% } %>
            &nbsp;
            <a href="/reparo/assets/<%=ServletUtils.urlEncode(hrack.getName())%>"><i class="icon-list"></i> Assets</a>
            &nbsp;
            <a onClick="$('body').addClass('loading');" href="/reparo/chassis/<%=ServletUtils.urlEncode(hrack.getName())%>"><i class="icon-th"></i> Chassis</a>
            &nbsp;
            <% if (supportedaz) { %>
                <a onClick="$('body').addClass('loading');" href="/reparo/chassis/loms/<%=ServletUtils.urlEncode(hrack.getName())%>"><i class="icon-hdd"></i> LOMs</a>
            <% } %>
        <% if (!stratusrack) { %>
            <br/><font color="#990033"><b>Rack is not managed by Stratus, functionality is limited.</b></font>
        <% } %>
        <% if (!supportedaz) { %>
            <br/><font color="#990033"><b>The availability zone is not supported by this Reparo instance, functionality is limited.</b></font>
        <% } %>
    </div>
<% } %>
