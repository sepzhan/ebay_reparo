<%@page import="com.ebay.cloud.reparo.domainconfig.*" %>
<%@page import="java.util.*" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <form method="POST" action="/reparo/tools/saveConfig">
        <div class="span11" style="margin:4px">
            <div class="box-header" style="background:#EFEFEF">
                Domain Config Editor
            </div>
            <div>
                <img src="/img/load.gif" id="loading-indicator" style="display:none; position:relative; left:210px" />
            </div>
            <table id="config_table" class="table table-bordered table-striped table-condensed">
                <tr>
                    <td>
                        <b>Domain Name</b>
                    </td>
                    <td>
                        <select id="domain" name="domain">
                            <option value="-1">--select one--</option>
                            <%
                            List<DomainConfig> domainConfigs = DomainConfigManager.getInstance().getDomainConfigs(username);
                            Collections.sort(domainConfigs, new Comparator<DomainConfig>(){
                                public int compare(DomainConfig c1, DomainConfig c2) {
                                    return c1.getDomainName().compareTo(c2.getDomainName());
                                }
                            });
                            for(DomainConfig domainConfig : domainConfigs) {
                            %>
                            <option value="<%=domainConfig.getDomainName()%>"><%=domainConfig.getDomainName()%></option>
                            <%
                            }
                            %>
                        </select>
                    </td>
                    <td>
                        <b>Description</b>
                    </td>
                </tr>
            </div>
        </table>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
    </form>
</div>

<script type="text/javascript">
        function createEditor(obj) {
            var type = obj["type"];
            if("Enum" == type) {
                var editor = "<select name=\"" + obj["name"] + "\"><option value=\"\"></option>";
                var values = obj["values"];
                if(values) {
                    var valueList = values.split(",");
                    for(var i in valueList) {
                        var v = valueList[i];
                        var selected = v == obj["value"] ? "selected" : "";
                        editor += "<option value=\"" + v + "\" " + selected + ">" + v + "</option>";
                    }
                }
                editor += "</select>";
                return editor;
            }
            else if("Boolean" == type) {
                var editor = "<input type=\"checkbox\" id=\"" + obj["name"] + "\" ";
                if("true" == obj["value"]) {
                    editor += "checked";
                }
                editor += "/><input type=\"hidden\" name=\"" + obj["name"] + "\" value=\"" + obj["value"] + "\"/>";
                return editor;
            }
            else {
                return "<input type=\"text\" name=\"" + obj["name"] + "\" value=\"" + obj["value"] + "\"/>";
            }
        }

        $(document).ready(function(){
            $('#domain').change(function(){
                var value = $(this).val();
                if(value != "-1") {
                    $('#loading-indicator').show();
                    $.post("/reparo/tools/getConfig?output=json", { 'domain': value }, function(data){
                        if(data.status.statusCode == 200) {
                            var content = data.result.metadata.content;
                            var list = eval(content);
                            $('#config_table').find("tr:gt(0)").remove();
                            for(var idx in list) {
                                var obj = list[idx];
                                $('#config_table').append("<tr><td><b>" + obj["name"] + "</b></td><td>" + createEditor(obj) + "</td><td>" + obj["description"] + "</td></tr>");
                            }
                        }
                        $('#loading-indicator').hide();
                        $('input[type="checkbox"]').change(function(){
                            var id = $(this).attr("id");
                            if($(this).is(':checked')) {
                                $("input[type=\"hidden\"][name=\"" + id + "\"]").val("true");
                            }
                            else {
                                $("input[type=\"hidden\"][name=\"" + id + "\"]").val("false");
                            }
                        });
                    });
                }
            });
        });
</script>
<%@include file="../../apifooter.jsp"%>
