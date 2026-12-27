// Focus & Set Version
$('.console-input').focus();
var ver = "3.5";
$('#ver').html(ver);

// Force Lowercase Inputa
$('.console-input').keyup(function() {
    //this.value = this.value.toLowerCase();
});

// Force Cursor to End
$('.console-input').keydown(function() {
    this.value = this.value;
});
$('.console-input').click(function() {
    this.value = this.value;
});

// Output to Console
function output(print) {
    var cmd = $('.console-input').val();
    if(cmd==""){cmd="<span style='opacity:0;'>...</span>";}
    $("#outputs").append("<span class='output-cmd-pre'>User ></span><span class='output-cmd'>" + cmd + "</span>");

    $.each(print, function(index, value) {
        cmd = "Site";
        cmd += " >";
        if (value == "") {
            value = "&nbsp;";
        }
        $("#outputs").append("<span class='output-text-pre'>" + cmd + "</span><span class='output-text'>" + value + "</span>");
    });

    $('.console-input').val("");
    //$('.console-input').focus();
    $("html, body").animate({
        scrollTop: $(document).height()
    }, 300);
}
// Output Branding


// Get User Command
$('.console-input').on('keypress', function(event) {
    if (event.which === 13) {
        var str = $(this).val();
        var data = str.split(' '); data.shift(); data = data.join(' ');
        var cmd = str.split(' ')[0];

        if (typeof cmds[cmd] == 'function') {
            if(cmds[cmd].length > 0) {
                cmds[cmd](data);
            } else {
                cmds[cmd]();
            }
        } else {
            output(["Command not found: '" + cmd + "'", "Use '/help' for list of commands."]);
        }
        $(this).val("");
    }
});
