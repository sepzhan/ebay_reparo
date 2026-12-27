<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewManager" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.api.data.PaasResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.PaasStatus" %>
<%@page import="org.apache.commons.codec.binary.Base64" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>


<link rel="stylesheet" href="/css/<%=PaasContext.getBuildId()%>/smartConsole/smartconsole.css">


<%
    EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
    String successMsg = it.getStatus().getMessage();
    EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
    String assetid="";
    if (result == null) {
%>
<b>Asset not found.</b>
<%
    }else{
        Entity asset = result.getFirst();
        assetid = asset.get(StateConstants.ASSETID).trim();

    }%>

<input type="hidden" id="user_name" value="<%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>">
<input type="hidden" id="assetid" value="<%=assetid%>">
    <div class='console'>
    <div class='console-inner'>
        <div id="outputs_<%=assetid%>"></div>
        <div class='console-prompt-box'>
            <span id="cmd_input_prefix_<%=assetid%>" class='console-label'>ipmi > <%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%> ></span>
            <input id="console-input_<%=assetid%>" type="text" class='console-input' disabled="true" placeholder="Type ipmi command...">
        </div>
    </div>
</div>


    <script type="text/javascript">

        var userName=$('#user_name').val();
        var solActivated = false;
        var sessionId_<%=assetid%> = "";
        var interval_<%=assetid%>;
        var inputPassword;


        $('#console-input_<%=assetid%>').val("Loading...");
        $.get("/css/smartConsole/welcome.css", function(data) {
            output_<%=assetid%>(data.replace(/ /g, '&nbsp;&nbsp;').split("\n"));
        });

        $.ajax({
            url:'/reparo/smartproxy/connect',
            contentType:"application/json",
            type: 'POST',
            dataType : 'JSON',
            data: '<%=assetid%>',
            cache : false,
            success:function(result){
            	//alert('<%=assetid%>:'+result.channelId);
                printResult_<%=assetid%>(result.result);
                sessionId_<%=assetid%> = result.channelId;
                interval_<%=assetid%> = startListening_<%=assetid%>();
                $('#console-input_<%=assetid%>').prop('disabled', false);
                $('#console-input_<%=assetid%>').focus();
            },
            error:function(errorMsg){
                printResult_<%=assetid%>(errorMsg.responseText);
            }
        });

        onmessage = function(event){
            if(event.data=="bye"){
                closeSession_<%=assetid%>();
            }else{
                printResult_<%=assetid%>(event.data);
            }
        }
        onclose = function(){
            alert("Socket has been closed");
            printResult_<%=assetid%>("Communication channel has been closed");
        }


        $('#console-input_<%=assetid%>').on('keypress', function(event) {
            if (event.which === 13) {
                var command = $(this).val();
                command = $.trim(command)
                if(command=='bye'){
                    $("#outputs_<%=assetid%>").append("<span class='output-cmd-pre'>"+userName+" ></span><span class='output-cmd'>" + command + "</span>");
                    closeSession_<%=assetid%>();
                }else{
                    if(command==""){
                        //cmd="<span style='opacity:0;'>...</span>";
                        if(solActivated && command!="sol deactivate"){
                            command = "\n"
                        }
                    }
                    if(!solActivated){
                       $("#outputs_<%=assetid%>").append("<span class='output-cmd-pre'>"+userName+" ></span><span class='output-cmd'>" + command + "</span>");
                    }
                    if(command){
                        sendCommand_<%=assetid%>(command)
                        $(this).val("");
                        $(this).prop('disabled', true);
                    }
                }
                if(command=="sol activate"){
                    solActivated=true;
                    $('#cmd_input_prefix_<%=assetid%>').text('sol > <%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%> >')
                }else if(solActivated&&command=="sol deactivate"){
                    solActivated=false;
                    $('#cmd_input_prefix_<%=assetid%>').text('ipmi > <%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%> >')
                }
            }
        });
        //------------------------interaction-------------------//
        // Output to Console
        function output_<%=assetid%>(print) {
            var cmd = $('#console-input_<%=assetid%>').val();

            $.each(print, function(index, value) {
                cmd=" &nbsp;";
                if(index==0&&!solActivated){
                    //cmd = '<%=assetid%>';
                    cmd = " >";
                }
                if (value == "") {
                    value = "&nbsp;";
                }
                $("#outputs_<%=assetid%>").append("<span class='output-text-pre' style='display:inline'>" + cmd + "</span><span class='output-text'>" + value + "</span>");
            });

            $('#console-input_<%=assetid%>').val("");
            //$('#console-input_<%=assetid%>').focus();
            /* $("html, body").animate({
                scrollTop: $(document).height()
            }, 300); */
        }

        function sendCommand_<%=assetid%>(command){
            $.ajax({
                url:'/reparo/smartproxy/execute',
                contentType:"application/json",
                type: 'POST',
                dataType : 'JSON',
                data:'{"sessionId":"'+sessionId_<%=assetid%>+'","command":"'+command+'"}',
                cache : false,
                success:function(data){
                	//alert(JSON.stringify(data)); 
                },
                error:function(){

                }
            });
        }

        function closeSession_<%=assetid%>(){
        	closeSession2('<%=assetid%>');
            <%-- $.ajax({
                url:'/reparo/smartproxy/close',
                contentType:"application/json",
                type: 'POST',
                data:sessionId_<%=assetid%>,
                dataType : 'JSON',
                cache : false,
                success:function(data){
                    onclose();
                },
                error:function(){
                }
            });
            if(interval_<%=assetid%>){
                clearInterval(interval_<%=assetid%>);
            } --%>
        }

        function startListening_<%=assetid%>(){
            return setInterval(function(){
                $.ajax({
                    url:'/reparo/smartproxy/readOutput?sessionId='+sessionId_<%=assetid%>,
                    contentType:"application/json",
                    type: 'GET',
                    cache : false,
                    success:function(data){
                        data = data.filter(function(el){
                            el=el.replace(/^\s+|\s+$/gm,'')
                            return el!=null&&el!="";
                        });
                        if(data.length>0){
                            data.forEach(function(result){
                                printResult_<%=assetid%>(result)
                            });
                            var lastMsg = data[data.length-1];
                            if(lastMsg.match(/login: [A-Z a-z][A-Z a-z]*/g)){
                                if(!inputPassword){
                                    inputPassword=true;
                                    $('#console-input_<%=assetid%>').prop('type','password');
                                    $('#console-input_<%=assetid%>').prop('placeholder','Type password...');
                                }
                            }else{
                                if(inputPassword){
                                    inputPassword=false;
                                    $('#console-input_<%=assetid%>').prop('type','text');
                                    $('#console-input_<%=assetid%>').prop('placeholder','Type ipmi command...');
                                }
                            }
                        }
                    },
                    error:function(error){
                        <%-- if(error.status==404){
                            printResult_<%=assetid%>("Communication failed, session not found at server side");
                        } --%>
                        closeSession_<%=assetid%>();
                    }
                });
            }, 1000);
        }

        function printResult_<%=assetid%>(result){
            /*if(!result.startsWith('\n')){
                result='\n'+result;
            }*/
            if(result){
                if(result.includes('\n')){
                    result = result.split('\n');
                }else{
                    result = [result];
                }
                output_<%=assetid%>(result);
                $('#console-input_<%=assetid%>').prop('disabled', false);
                $('#console-input_<%=assetid%>').focus();
                /*if(!solActivated||(solActivated&&result=='sol end')){
                    ;
                }*/
            }
        }

        //------------------------interaction-------------------//
        $(window).on("unload", function () {
            closeSession_<%=assetid%>();
        })
    </script>
    
