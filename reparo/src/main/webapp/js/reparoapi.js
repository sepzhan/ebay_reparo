// The REPARO API object.
var REPAROAPI = function(siteuri) {

	// PRIVATE CONSTANTS:
	// Production URLS:
	var siteUri = siteuri;

	// PRIVATE ATTRIBUTES:
	var onUpdateHandlerArray = new Array();
	var onRequestArray = new Array();
	var onResponseArray = new Array();
	var onErrorHandlerArray = new Array();
	var onAlertHandlerArray = new Array();
	var onSuccessHandlerArray = new Array();

	this.Request = null;
	this.Response = null;
	this.JSON = null;
	this.MSEC = 0;
    this.debug = false;
    this.all = false;
    this.skip = 0;
    this.total = 0;
    this.results = 100;
    this.username = 'unknown';
    this.isAdmin = 'true';

	// PUBLIC METHODS:
	this.call = function(method, params, updateHandler) {
		var hParams = {};
        hParams['X-EBAY-SOA-OPERATION-NAME'] = method;
        hParams['X-EBAY-SOA-SECURITY-USERID'] = this.username;

        var cmd;
        if ($.isEmptyObject(params))
            cmd = "GET ";
        else
            cmd = "POST ";
        cmd += siteUri + method;
        if (!$.isEmptyObject(params))
            cmd += ' ARGS: ' + JSON.stringify(params);

        if (this.debug) {
		    this.onrequest(method, cmd);
        }
		this.submitCall(this, siteUri, method, params, hParams, updateHandler);
	}

	// Function attachEvent() attaches the handler function specified by
	// 'handler' to the specified event. The value provided in the
	// argument handler will be eval'ed when the event with the specified
	// eventName is fired.	Note that the handler argument can be a string
	// or a pointer to a method.  Also, the handler will always be eval'ed
	// in the global context.
	this.attachEvent = function(eventName, handler) {
		switch(eventName) {
			case 'onupdate':
				var index = onUpdateHandlerArray.length;
				onUpdateHandlerArray[index] = handler;
				break;
			case 'onerror':
				var index = onErrorHandlerArray.length;
				onErrorHandlerArray[index] = handler;
				break;
			case 'onalert':
				var index = onAlertHandlerArray.length;
				onAlertHandlerArray[index] = handler;
				break;
			case 'onsuccess':
				var index = onSuccessHandlerArray.length;
				onSuccessHandlerArray[index] = handler;
				break;
			case 'onrequest':
				var index = onRequestArray.length;
				onRequestArray[index] = handler;
				break;
			case 'onresponse':
				var index = onResponseArray.length;
				onResponseArray[index] = handler;
				break;
		}
		return(true);
	}

	// PRIVATE METHODS:
	this.onupdate = function(methodName, methodFunc) {
		for (var i=0; i < onUpdateHandlerArray.length; i++) {
            eval(onUpdateHandlerArray[i]+'("'+methodName+'",'+methodFunc+');');
		}
	}
	this.onerror = function(errorMessage) {
		for (var i=0; i < onErrorHandlerArray.length; i++) {
			eval(onErrorHandlerArray[i]+'("'+errorMessage+'");');
		}
    }
	this.onalert = function(alertMessage) {
		for (var i=0; i < onAlertHandlerArray.length; i++) {
			eval(onAlertHandlerArray[i]+'("'+alertMessage+'");');
		}
	}
	this.onsuccess = function(successMessage) {
		for (var i=0; i < onSuccessHandlerArray.length; i++) {
			eval(onSuccessHandlerArray[i]+'("'+successMessage+'");');
		}
	}
	this.onrequest = function(methodName, cmd) {
        this.Request = this.escapeString(cmd);
		for (var i=0; i < onRequestArray.length; i++) {
			eval(onRequestArray[i]+'("' + methodName + '");');
		}
	}
	this.onresponse = function(methodName, resp) {
        this.Response = this.escapeString(resp);
		for (var i=0; i < onResponseArray.length; i++) {
			eval(onResponseArray[i]+'("' + methodName + '");');
		}
	}
    this.escapeString = function(string) {
        var newstr = string.replace(/'/g,"\'");
        return(newstr.replace(/"/g,'\"'));
    }
	this.submitCall = function(callback, url, method, params, headerParams, updateHandler) {
        var ajaxType = "GET";
        if (!$.isEmptyObject(params))
            ajaxType = "POST";

		var cb = callback;
        var hParams = headerParams;
        var methodName = method;
        var updateFunc = updateHandler;
        var startMSEC = new Date().getTime();

        params.respformat = 'json';
		var req = $.ajax({
			url : url + method,
			global: false,
			type: ajaxType,
            data: $.param(params),
			dataType: "json",
			timeout : 300000,
			beforeSend: function(req) {
				if (hParams) {
					for (name in hParams) {
						if (hParams[name]) {
							req.setRequestHeader(name, hParams[name]);
						}
					}
				}
			},
			success: function(data, status) {
                var stopMSEC = new Date().getTime();
                cb.MSEC = stopMSEC - startMSEC;
                cb.JSON = data;

				if (data.status !== undefined && data.status.status != "OK") {
					cb.onerror(data.status.message);
                }
				if (data.status !== undefined && data.status.outages !== undefined) {
                    var msg = "Service outage in effect: ";
                    for (var o = 0; o < data.status.outages.length; o++) {
                        msg += data.status.outages[o].errorReason + ' ';
                    }
					cb.onalert(msg);
                }
                if (cb.debug)
                    cb.onresponse(methodName, $.toJSON(data, 0, 1));
				cb.onupdate(methodName, updateFunc);
			},
			error: function (xhr, textStatus, errorThrown) {
                var stopMSEC = new Date().getTime();
                cb.MSEC = stopMSEC - startMSEC;
                cb.onerror("Action failed: " + methodName + " ["+errorThrown+"]");
			}
		});
	}

    // Function saveState() saves application state to a cookie, so that it
    // can be reloaded later if the user returns to this page.
	this.saveState = function() {
        var stateCookie = new Cookie(document, "REPAROState", 720, "/");
        stateCookie.debug = this.debug;
        stateCookie.results = this.results;
        stateCookie.store();
    }

    // Function loadState() restores the application state from the stateCookie.
    this.loadState = function() {
        var stateCookie = new Cookie(document, "REPAROState");
        if (stateCookie.load()) {
            if (stateCookie.debug !== undefined)
                this.debug = (stateCookie.debug == "true") ? true : false;
            if (stateCookie.results !== undefined)
                this.results = parseInt(stateCookie.results);
            if (this.results < 20) {
                this.results = 20;
            }
        }
    }
}
