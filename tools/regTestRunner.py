#!/usr/bin/python

import urllib
import urllib2
import cookielib
import time
import argparse
import sys

def PRINT(msg):
    print "[TEST] %s" % msg

class TestRunner(object):
    ''' runner for reparo regression test'''
    USER = "autouser"
    PASSWORD = "silktestt"
    TIMEOUT = 3600 * 5
    OUPUT_START = "<blockquote><pre>"
    OUTPUT_STOP = "</pre></blockquote>"

    def __init__(self, tests, url, app):
        ''' constructor '''
        cj = cookielib.CookieJar()
        self.opener = urllib2.build_opener(urllib2.HTTPCookieProcessor(cj))
        self.result = []
        self.output = None
        self.succeed = False
        self.tests = tests.split(",")
        self.url = url
        self.app = app

    def login(self):
        ''' login '''
        body = urllib.urlencode([("repaorun", TestRunner.USER), ("reparopw", TestRunner.PASSWORD)])
        self.opener.open('%s/Login' % self.url, body)

    def isTestRunning(self):
        ''' check whether there is test running '''
        resp = self.opener.open("%s/test/index.jsp" % self.url)
        r = resp.read()
        if r.find("Smoke tests running...") == -1:
            return False

        return True

    def startTest(self):
        ''' start test '''
        if self.isTestRunning():
            PRINT("Another smoke test is already running, pull result for existing smoke test...")
            return

        parameters = [("method", "smokeTest"),
                      ("appServiceId", self.app)]
        for test in self.tests:
            parameters.append(("tests", test))

        body = urllib.urlencode(parameters);
        resp = self.opener.open("%s/test/index.jsp" % self.url, body)
        if resp.code != 200:
            PRINT("Failed to start test!")
        else:
            PRINT("Regression test started!")

    def pullTestResult(self):
        ''' pull test result '''
        startTime = time.time()
        stop = False
        PRINT("-------------------------------Test Result-----------------------------------------------------------")
        while (stop != True and startTime + TestRunner.TIMEOUT > time.time()):
            resp = self.opener.open('%s/test/results.html' % self.url, timeout = 120)
            r = resp.readlines()
            #print new result
            if len(self.result) < len(r):
                for i in range(len(self.result), len(r)):
                    print r[i]

                    if (r[i].find("SmokeTests SUCCEEDED!") != -1):
                        stop = True
                        self.succeed = True
                    elif (r[i].find("SmokeTests FAILED!") != -1):
                        stop = True

                self.result = r

            time.sleep(10)

    def printTestOutput(self):
        ''' pull test output '''
        PRINT("-------------------------------Test Output-----------------------------------------------------------")
        resp = self.opener.open('%s/test/results.jsp' % self.url, timeout = 120)
        output = resp.read()
        if output.find(TestRunner.OUPUT_START) and output.find(TestRunner.OUTPUT_STOP):
            print output[output.find(TestRunner.OUPUT_START) + len(TestRunner.OUPUT_START) : output.find(TestRunner.OUTPUT_STOP)]
        else:
            print output

    def exit(self):
        ''' exit the program '''
        if self.succeed:
            sys.exit(0)
        sys.exit(1)

if __name__ == "__main__":
    #parse argument
    parser = argparse.ArgumentParser(description = 'reparo regression test runner')
    parser.add_argument('--version', action = 'version', version = '%(prog)s 1.0')
    parser.add_argument('--tests', action = 'store', required = True)
    parser.add_argument('--url', action = 'store', default = "http://phx5qa01c-2fc0.stratus.phx.qa.ebay.com:8080", required = True)
    parser.add_argument('--app', action = 'store', default = "/ENVgi1zmlaztt/fp6node1-app__ENVgi1zmlaztt", required = True)
    args = parser.parse_args()

    runner = TestRunner(args.tests, args.url, args.app)
    runner.login()
    runner.startTest()
    runner.pullTestResult()
    runner.printTestOutput()
    runner.exit()
