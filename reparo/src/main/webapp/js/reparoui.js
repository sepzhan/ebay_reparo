// Function REPAROInterfaces() is an object that contains a variety of utility
// methods for processing search results metadata.
// These methods are available in the global REPAROUI object.
var REPAROInterfaces = function() {

    this.goToAPI = function(aname) {
        try {
            if (!$.browser.mozilla) {
                // $('#apiFrame').scrollTo('a[name=' + aname + ']');

                var apiFrame = $('#apiFrame').contents();
                var p = apiFrame.find('a[name='+aname+']');
                if (p !== undefined) {
                    apiFrame.find("html, body").animate({ scrollTop: p.offset().top - 60 }, { duration: 'fast', easing: 'swing' });
                }
            }
        } catch (err) {
            //ignore
        }
    }
    this.hasResult = function(ss) {
        return (ss.JSON.result !== undefined &&
            ss.JSON.result.totalNum !== undefined &&
            ss.JSON.result.result !== undefined &&
            ss.JSON.result.result.length > 0);
    }
    this.getResult = function(ss) {
        if (ss.JSON.result.totalNum !== undefined &&
            ss.JSON.result.result !== undefined &&
            ss.JSON.result.result.length == 1) {
            return ss.JSON.result.result[0];
        } else {
            return null;
        }
    }

    this.getParameter = function(href, name, dflt) {
        name = name.replace(/[\[]/,"\\\[").replace(/[\]]/,"\\\]");
        var regexS = "[\\?&]"+name+"=([^&#]*)";
        var regex = new RegExp( regexS );
        var results = regex.exec( href );
        if (!results)
            return dflt;
        else
            return unescape(results[1]).replace(/\+/g,' ');
    }

    this.getLabel = function(p, prop) {
        if (p.properties !== undefined && prop in p.properties) {
            var val = p.properties[prop];
            if (val != undefined && val != null && val != '') {
                return val;
            }
        }
        var label = p.path;
        var n = label.lastIndexOf("/");
        if (n >= 0) {
            label = label.substring(n + 1);
        }
        n = label.lastIndexOf("__");
        if (n >= 0) {
            return label.substring(n + 2);
        }
        return label;
    }

    this.formatBoolean = function(name, val, warn, tipid, tipheader, tipbody) {
        var val = this.formatVal(name, val);
        theHTML = '<a href="#" id="' + tipid + '" rel="popover" data-content="' + tipbody+ '" data-original-title="' + tipheader + '">';
        if (val && val != 'false') {
            theHTML += '<button class="btn btn-mini btn-success disabled"><i class="icon-thumbs-up icon-white"></i></button>';
        } else if (warn) {
            theHTML += '<button class="btn btn-mini btn-warning disabled"><i class="icon-hand-right icon-white"></i></button>';
        } else {
            theHTML += '<button class="btn btn-mini btn-danger disabled"><i class="icon-thumbs-down icon-white"></i></button>';
        }
        theHTML += '</a>';
        return theHTML;
    }

    this.formatGO = function(fqdn) {
        return '<a href="/reparo/go/' + fqdn + '">' + fqdn + '</a>';
    }

    this.formatVal = function(name, val) {
        if (val == undefined || val == null || val == 'null') {
            if (name == 'lbstatus') {
                return 'n/a';
            } if (name == 'pkgStatus') {
                return 'available';
            }
            return '';
        }
        if (val.value !== undefined)
            val = val.value;
        if (typeof val == "object") {
            if ($.isEmptyObject(val)) {
                val = '';
            } else {
                val = JSON.stringify(val);
            }
        } else if (name == 'indexTime' && (typeof val == "number")) {
            var myDate = new Date(val);
            val = REPAROUTIL.ISODateString(myDate);
        } else if (name != null && name.endsWith('Time') && (typeof val == "number")) {
            var myDate = new Date(val * 1000);
            val = REPAROUTIL.ISODateString(myDate);
        } else if (name != null && name.endsWith('Time') && (typeof val == "string") &&
            val != "" && val != "null") {
            var myDate = new Date(parseInt(val) * 1000);
            val = REPAROUTIL.ISODateString(myDate);
        } else if ((name == "agentHealth" || name == 'computeState') && (typeof val == "string") &&
            val != "" && val != "null") {
            if (val == 'healthy') {
                val = '<span class="alert-success">healthy</span>';
            } else if (val == 'maintenance') {
                val = '<span class="alert-error">maintenance</span>';
            } else {
                val = '<span class="alert-error">' + val + '</span>';
            }
        } else if (name == "agentHealthy" && (typeof val == "boolean")) {
            if (val == true) {
                val = '<span class="alert-success">healthy</span>';
            } else {
                val = '<span class="alert-error">down</span>';
            }
        } else if ((name == "pingstatus") && (typeof val == "string")) {
            if (val == 'true') {
                val = '<span class="label label-success">alive</span>';
            } else {
                val = '<span class="label label-important">dead</span>';
            }
        } else if ((name == "servicestatus") && (typeof val == "string")) {
            if (val == 'OK') {
                val = '<span class="label label-success">ok</span>';
            } else if (val == 'DOWN' || val == 'WARNING') {
                val = '<span class="label label-important">down</span>';
            }
        } else if ((name == "assetStatus" || name == "status") && (typeof val == "string")) {
            if (val == 'live' || val == 'LIVE') {
                val = '<span class="label label-success">' + val + '</span>';
            } else {
                val = '<span class="label label-warning">' + val + '</span>';
            }
        } else if ((name == "lbstatus") && (typeof val == "string")) {
            if (val == '') {
                val = 'n/a';
            } else {
                var lbms = val.split(",")
                var lval = '';
                if (lbms) {
                    for (var i = 0; i < lbms.length; i++) {
                        var parts = lbms[i].split("=");
                        if (!parts || parts.length != 2) {
                            continue;
                        }
                        var subparts = parts[0].split(":");
                        if (!subparts || subparts.length != 2) {
                            continue;
                        }
                        if (parts[1] == 'up') {
                            lval += ' <span class="label label-success">serving ' + subparts[1] + '</span>';
                        } else if (parts[1] == 'down') {
                            lval += ' <span class="label label-important">app-down ' + subparts[1] + '</span>';
                        } else {
                            lval += ' <span class="label label-warning">' + parts[1] + ' ' + subparts[1] + '</span>';
                        }
                    }
                    val = lval;
                } else {
                    val = lbstatus;
                }
            }
        } else if (name == "lockedBy" && (typeof val == "string") &&
            val != "" && val != "null") {
            val += " locked";
        }

        if ((name == 'statusMessage' || name == 'errorMessage') && typeof val == "string") {
            val = val.replace(/\\\\n/g,'<br>').replace(/\\n/g,'<br>').replace(/\n/g,'<br>').replace(/\\/g,'');
        }

        if (name == 'statusMessage' && typeof val == "string") {
            if (val.endsWith(']')) {
                var pos = val.lastIndexOf('[');
                if (pos > 0) {
                    val = val.substring(0, pos);
                }
            }
        }

        return val;
    }

    this.formatArray = function(name, val) {
        if (val == undefined || val == null || val == 'null') {
            return '';
        }
        if (val.value !== undefined)
            val = val.value;
        if (typeof val == "object") {
            if ($.isEmptyObject(val)) {
                val = '';
            } else {
                val = JSON.stringify(val);
            }
        } else if (typeof val == "string" && val != "" && val != "null" && val.length > 0) {
            var items = eval(val);
            theHTML = '';
            for (var i=0; i < items.length; i++) {
                var item = items[i];
                for (var prop in item) {
                    if (theHTML.length > 0) {
                        theHTML += ', ';
                    }
                    theHTML += prop + ': ' + item[prop];
                }
            }
            val = theHTML;
        }
        return val;
    }

    this.isEmpty = function(obj) {
        for (var prop in obj) {
            if (obj.hasOwnProperty(prop)) {
                return false;
            }
        }
        return true;
    }
}
var REPAROUI = new REPAROInterfaces();
