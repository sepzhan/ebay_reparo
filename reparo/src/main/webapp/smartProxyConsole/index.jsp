<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@ page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@include file="../header.jsp"%>
<link rel="stylesheet" href="/css/<%=PaasContext.getBuildId()%>/smartConsole/smartconsole.css">
<script src="/js/<%=PaasContext.getBuildId()%>/smartConsole/smartconsole.js"></script>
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
        <div id="outputs"></div>
        <div class='console-prompt-box'>
            <span id="cmd_input_prefix" class='console-label'>ipmi > <%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%> ></span>
            <input type="text" class='console-input' disabled="true" placeholder="Type ipmi command...">
        </div>
    </div>
</div>


    <script type="text/javascript">

        var userName=$('#user_name').val();
        var solActivated = false;
        var sessionId = "";
        var interval;
        var inputPassword;


        $('.console-input').val("Loading...");
        $.get("/css/smartConsole/welcome.css", function(data) {
            output(data.replace(/ /g, '&nbsp;&nbsp;').split("\n"));
        });

        $.ajax({
            url:'/reparo/smartproxy/connect',
            contentType:"application/json",
            type: 'POST',
            dataType : 'JSON',
            data: '<%=assetid%>',
            cache : false,
            success:function(result){
                printResult(result.result);
                sessionId = result.channelId;
                interval = startListening();
                $('.console-input').prop('disabled', false);
                $('.console-input').focus();
            },
            error:function(errorMsg){
                printResult(errorMsg.responseText);
            }
        });

        onmessage = function(event){
            if(event.data=="bye"){
                closeSession();
            }else{
                printResult(event.data);
            }
        }
        onclose = function(){
            alert("Socket has been closed");
            printResult("Communication channel has been closed");
        }


        $('.console-input').on('keypress', function(event) {
            if (event.which === 13) {
                var command = $(this).val();
                command = $.trim(command)
                if(command=='bye'){
                    $("#outputs").append("<span class='output-cmd-pre'>"+userName+" ></span><span class='output-cmd'>" + command + "</span>");
                    closeSession();
                }else{
                    if(command==""){
                        //cmd="<span style='opacity:0;'>...</span>";
                        if(solActivated && command!="sol deactivate"){
                            command = "\n"
                        }
                    }
                    if(!solActivated){
                       $("#outputs").append("<span class='output-cmd-pre'>"+userName+" ></span><span class='output-cmd'>" + command + "</span>");
                    }
                    if(command){
                        sendCommand(command)
                        $(this).val("");
                        $(this).prop('disabled', true);
                    }
                }
                if(command=="sol activate"){
                    solActivated=true;
                    $('#cmd_input_prefix').text('sol > <%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%> >')
                }else if(solActivated&&command=="sol deactivate"){
                    solActivated=false;
                    $('#cmd_input_prefix').text('ipmi > <%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%> >')
                }
            }
        });
        //------------------------interaction-------------------//
        // Output to Console
        function output(print) {
            var cmd = $('.console-input').val();

            $.each(print, function(index, value) {
                cmd=" &nbsp;";
                if(index==0&&!solActivated){
                    //cmd = '<%=assetid%>';
                    cmd = " >";
                }
                if (value == "") {
                    value = "&nbsp;";
                }
                $("#outputs").append("<span class='output-text-pre' style='display:inline'>" + cmd + "</span><span class='output-text'>" + value + "</span>");
            });

            $('.console-input').val("");
            //$('.console-input').focus();
            $("html, body").animate({
                scrollTop: $(document).height()
            }, 300);
        }

        function sendCommand(command){
            $.ajax({
                url:'/reparo/smartproxy/execute',
                contentType:"application/json",
                type: 'POST',
                dataType : 'JSON',
                data:'{"sessionId":"'+sessionId+'","command":"'+command+'"}',
                cache : false,
                success:function(data){

                },
                error:function(){

                }
            });
        }

        function closeSession(){
            $.ajax({
                url:'/reparo/smartproxy/close',
                contentType:"application/json",
                type: 'POST',
                data:sessionId,
                dataType : 'JSON',
                cache : false,
                success:function(data){
                    onclose();
                },
                error:function(){
                }
            });
            if(interval){
                clearInterval(interval);
            }
        }

        function startListening(){
            return setInterval(function(){
                $.ajax({
                    url:'/reparo/smartproxy/readOutput?sessionId='+sessionId,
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
                                printResult(result)
                            });
                            var lastMsg = data[data.length-1];
                            if(lastMsg.match(/login: [A-Z a-z][A-Z a-z]*/g)){
                                if(!inputPassword){
                                    inputPassword=true;
                                    $('.console-input').prop('type','password');
                                    $('.console-input').prop('placeholder','Type password...');
                                }
                            }else{
                                if(inputPassword){
                                    inputPassword=false;
                                    $('.console-input').prop('type','text');
                                    $('.console-input').prop('placeholder','Type ipmi command...');
                                }
                            }
                        }
                    },
                    error:function(error){
                        if(error.isRejected()){
                            printResult("Communication failed, connection get rejected by server");
                        }
                        if(error.status==404){
                            printResult("Communication failed, session not found at server side");
                        }
                        closeSession();
                    }
                });
            }, 1000);
        }

        function printResult(result){
            /*if(!result.startsWith('\n')){
                result='\n'+result;
            }*/
            if(result){
                if(result.includes('\n')){
                    result = result.split('\n');
                }else{
                    result = [result];
                }
                output(result);
                $('.console-input').prop('disabled', false);
                $('.console-input').focus();
                /*if(!solActivated||(solActivated&&result=='sol end')){
                    ;
                }*/
            }
        }

        //------------------------interaction-------------------//
        $(window).on("unload", function () {
            closeSession();
        })
    </script>

<%@include file="../apifooter.jsp"%>