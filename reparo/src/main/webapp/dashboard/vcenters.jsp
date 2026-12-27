<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="vcenters" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No VCenters found.</b>
<% } else { %>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr><td><b>Total VCenters</b><br/><div class="btn btn-small"><h4><%=result.getTotalNum()%></h4></div></td></tr>
    </tbody></table>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>    
    <tr><th>Hostname</th><th>Status</th>
    <th style="text-align:right !important">Server Count</th>
    <th style="text-align:right !important">VM Count</th>
    <th style="text-align:right !important">Days Down</th></tr></thead><tbody>
    <% for (Entity entity : result.getResult()) { %>
        <tr valign=top>
            <td><a href="/reparo/search/vcenter/<%=ServletUtils.urlEncode(entity.get(StateConstants.HOSTNAME))%>"><%=entity.get(StateConstants.HOSTNAME)%></a></td>
            <td>
                <% if ("true".equals(entity.get(StateConstants.STATUS))) { %>
                    <span class='alert-success'><i class='icon-thumbs-up'></i></span>
                <% } else { %>
                    <span class='alert-error'><i class='icon-thumbs-down'></i></span>
                <% } %>
            </td>
            <td style="text-align:right !important"><%=entity.get(StateConstants.NUMBER_OF_SERVERS)%></td>
            <td style="text-align:right !important"><%=entity.get(StateConstants.NUMBER_OF_VMS)%></td>
            <td style="text-align:right !important"><%=entity.get(StateConstants.DAYS_DOWN)%></td>
       </tr>
    <% } %>
    <% if (result.getTotalNum() == 0) { %>
        <tr><td colspan=5><b>No VCenters indexed.</b></td></tr>
    <% } %>
    </tbody>
    <tfoot>
        <tr class="summary">
          <td colspan=2>Total</td>
          <td id="servercount" style="text-align:right !important"></td>
          <td id="vmcount" style="text-align:right !important"></td>
          <td></td>
          </tr>
    </tfoot>
    </table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    $("#servercount").html(REPAROUTIL.sumOfColumns("sTable", 3, true));
    $("#vmcount").html(REPAROUTIL.sumOfColumns("sTable", 4, true));
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
