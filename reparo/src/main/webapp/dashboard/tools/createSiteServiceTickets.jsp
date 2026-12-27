<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
  <jsp:param name="header" value="createSiteServiceTickets" />
</jsp:include>
<div class="resultdata">
  <div class="span11" style="margin:4px">
    <div class="box-header" style="background:#EFEFEF">
      <i class="icon-wrench"></i> Bulk Create Site Service Tickets
    </div>
    <div class="box-table"><div class="content-inner">
      <form method="POST" action="/reparo/tools/createsiteserviceticket" onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
          <tr valign=top>
            <td><b>Assets</b></td>
            <td>
              <textarea id="assets" required style="width: 500px;" name="assetIDs" rows="15" class="span10" placeholder="ASSET00999999,ASSET00999998"></textarea>
              <br />
              <small>*You can paste in Asset IDs one per line, they don't need to be comma separated</small>
            </td>
          </tr>
          <tr>
            <td><b>Ticket Title&nbsp;&nbsp;</b></td>
            <td><input type="text" name="title" required></td>
          </tr>
          <tr>
          <tr>
            <td><b>Ticket Description&nbsp;&nbsp;</b></td>
            <td><textarea class="span10" style="width: 500px;" required name="description" rows="3"></textarea></td>
          </tr>
        </table>
        <br />
        <input class="btn btn-primary" style="position: relative; top: 10px; width: 220px" type="submit" value="Bulk Create Tickets">
      </form>
    </div>
      <%
        EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
        EntityResult result = (it == null ? null : (it.getResult() == null) ? null : it.getResult());
        if (result != null) {
          int status = it.getStatus().getStatusCode();
          if (status == 200) {
      %>
      <br>
      <h4>Output:</h4>
      <table border="1" cellpadding="2">
        <tr><th>Asset</th><th>Ticket ID</th></tr>
        <% for (Entity ticket : result.getResult()) { %>
        <tr>
          <td><%=ticket.getName()%></td>
          <td><%=ticket.get("ticketId")%></td>
        </tr>
        <% } %>
      </table>
      <%
          }
        }
      %>
    </div>
  </div>
  <%@include file="../../apifooter.jsp"%>
  <script>
    function validateForm() {
      var assets = document.getElementById('assets').value.trim();
      if (!assets) {
        alert('Please enter at least one asset.');
        return false;
      }
      return true;
    }
  </script>