#! /usr/bin/python

import json
import urllib2
import sys

OUTPUT='[AGENT_MESSAGE]{"progress": 100, "result":'

if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '-c':
        out = {}
        out['timeout'] = 5
        out['timeinterval'] = 10
    else:    
        req = urllib2.Request("http://127.0.0.1:8080/reparo/admin/ValidateInternals")
        response = urllib2.urlopen(req)
        the_page = response.read()
        out = []
        result = json.loads(the_page)['result']
        for key in result['counters']:
            out.append({"key": key, "value":result['counters'][key]})
        for key in result['systemstatus']:
            out.append({"key": key, "value":result['systemstatus'][key]})
    sys.stdout.write(OUTPUT + json.dumps(out, sort_keys=True) + "}\n")


