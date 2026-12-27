package com.ebay.cloud.reparo.index;

/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

public class CharUtility
{

    /**
     * Returns an int value that is negative if cCompare comes before cRef in the alphabet, zero if
     * the two are equal, and positive if cCompare comes after cRef in the alphabet.
     */
    public static int compareCharsAlphabetically(char cCompare, char cRef)
    {
        return (alphabetizeChar(cCompare) - alphabetizeChar(cRef));
    }

    private static int alphabetizeChar(char c)
    {
        if (c < 65)
            return c;
        if (c < 89)
            return (2 * c) - 65;
        if (c < 97)
            return c + 24;
        if (c < 121)
            return (2 * c) - 128;
        return c;
    }
}
