<%@page import="java.util.List" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.messaging.MessagingManager" %>
<%@page import="com.ebay.cloud.reparo.messaging.MessagingUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%
Entity mentity = (Entity)pageContext.getAttribute("view");
List<Entity> messages = (List<Entity>)pageContext.getAttribute("messages");
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <img style="vertical-align:text-top" height="16" width="16" src="/img/rss.png"> Activity
            <% if ((mentity != null) && MessagingManager.MESSAGING_ENABLE) { %>
                <span style="float:right">
                <a title="Add activity message" href="#sendmessage" data-toggle="modal"><i class="icon-edit"></i><small>add message</small></a>
                </span>
            <% } %>
        </div>
       <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed"><thead>
                <tr><th>Date</th><th>Message</th></tr>
            </thead>
            <tbody>
            <%
            if (messages != null && messages.size() > 0) {
                for (Entity msg : messages) {
            %>
                    <tr><td nowrap width="10%"><small><%=msg.get("date")%></small></td>
                    <td><%=MessagingUtil.format(msg.get("message"))%></td></tr>
            <% 
                } 
            } else { 
            %>
                <tr><td colspan=6>No activity found.</td></tr>
            <% } %>
            </tbody></table>
            </div>
        </div>
    </div>
    <div class="modal fade hide" id="sendmessage">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Add Activity Message</h3>
        </div>
        <div class="modal-body">
        <form id="d-form" onSubmit="sendMessage();return false;">
            <b>Opsview</b> <i><%=mentity.getName()%></i> message<br/>
            <input placeholder="activity message..." id="message" type="text" class="input-xxlarge" maxlength="120" name="message" value="">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="sendMessage()">Send</a>
        </div>
    </div>
    <script type="text/javascript">
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        function sendMessage() {
            $('#sendmessage').modal('hide');
            handleSuccess("Adding activity message, please wait one moment...");
            hideContainer('ErrorPanelDiv');
            SS.call("messaging/send",
                {   'id': '<%=OpsviewUtil.getMessagingId(mentity)%>',
                    'type': 'View',
                    'category': 'msg',
                    'message': $('#message').val() },
                updateCB);
        }
    </script>
