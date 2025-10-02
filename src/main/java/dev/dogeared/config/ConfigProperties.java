package dev.dogeared.config;

import dev.dogeared.model.Top10Item;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties
public class ConfigProperties {
    private OwaspLlm owasp = new OwaspLlm();
    private Completion completion = new Completion();
    private RateLimiting rateLimiting = new RateLimiting();
    private Application application = new Application();
    private EGifter eGifter = new EGifter();
    private QuotaGuard quotaGuard = new QuotaGuard();
    private RoboHash roboHash = new RoboHash();

    public OwaspLlm getOwasp() {
        return owasp;
    }

    public void setOwasp(OwaspLlm owasp) {
        this.owasp = owasp;
    }

    public Completion getCompletion() {
        return completion;
    }

    public void setCompletion(Completion completion) {
        this.completion = completion;
    }

    public RateLimiting getRateLimiting() {
        return rateLimiting;
    }

    public void setRateLimiting(RateLimiting rateLimiting) {
        this.rateLimiting = rateLimiting;
    }

    public Application getApplication() {
        return application;
    }

    public void setApplication(Application application) {
        this.application = application;
    }

    public EGifter getEGifter() {
        return eGifter;
    }

    public void setEGifter(EGifter eGifter) {
        this.eGifter = eGifter;
    }

    public QuotaGuard getQuotaGuard() {
        return quotaGuard;
    }

    public void setQuotaGuard(QuotaGuard quotaGuard) {
        this.quotaGuard = quotaGuard;
    }

    public RoboHash getRoboHash() {
        return roboHash;
    }

    public void setRoboHash(RoboHash roboHash) {
        this.roboHash = roboHash;
    }

    public static class OwaspLlm {
        private Top10 top10 = new Top10();

        public Top10 getTop10() {
            return top10;
        }

        public void setTop10(Top10 top10) {
            this.top10 = top10;
        }

        public static class Top10 {
            private List<Top10Item> items;

            public List<Top10Item> getItems() {
                return items;
            }

            public void setItems(List<Top10Item> items) {
                this.items = items;
            }
        }
    }

    public static class Completion {
        private List<String> messages;

        public List<String> getMessages() {
            return messages;
        }

        public void setMessages(List<String> messages) {
            this.messages = messages;
        }
    }

    public static class Tokens {
        private String sharedSecret;
        private Challenge challenge = new Challenge();
        private CompletionToken completion = new CompletionToken();

        public String getSharedSecret() {
            return sharedSecret;
        }

        public void setSharedSecret(String sharedSecret) {
            this.sharedSecret = sharedSecret;
        }

        public Challenge getChallenge() {
            return challenge;
        }

        public void setChallenge(Challenge challenge) {
            this.challenge = challenge;
        }

        public CompletionToken getCompletion() {
            return completion;
        }

        public void setCompletion(CompletionToken completion) {
            this.completion = completion;
        }

        public static class Challenge {
            private long expiration;

            public long getExpiration() {
                return expiration;
            }

            public void setExpiration(long expiration) {
                this.expiration = expiration;
            }
        }

        public static class CompletionToken {
            private long expiration;

            public long getExpiration() {
                return expiration;
            }

            public void setExpiration(long expiration) {
                this.expiration = expiration;
            }
        }
    }

    public static class Scm {
        private ScmProps github = new ScmProps();
        private ScmProps gitlab = new ScmProps();
        private ScmProps bitBucket = new ScmProps();

        public ScmProps getGithub() {
            return github;
        }

        public void setGithub(ScmProps github) {
            this.github = github;
        }

        public ScmProps getGitlab() {
            return gitlab;
        }

        public void setGitlab(ScmProps gitlab) {
            this.gitlab = gitlab;
        }

        public ScmProps getBitBucket() {
            return bitBucket;
        }

        public void setBitBucket(ScmProps bitBucket) {
            this.bitBucket = bitBucket;
        }

        public static class ScmProps {
            private String apiBaseUrl;
            private String graphqlBaseUrl;
            private String accessToken;

            public String getApiBaseUrl() {
                return apiBaseUrl;
            }

            public void setApiBaseUrl(String apiBaseUrl) {
                this.apiBaseUrl = apiBaseUrl;
            }

            public String getGraphqlBaseUrl() {
                return graphqlBaseUrl;
            }

            public void setGraphqlBaseUrl(String graphqlBaseUrl) {
                this.graphqlBaseUrl = graphqlBaseUrl;
            }

            public String getAccessToken() {
                return accessToken;
            }

            public void setAccessToken(String accessToken) {
                this.accessToken = accessToken;
            }
        }
    }

    public static class RateLimiting {
        private int burstCapacity = 5;
        private int requestsPerMinute = 10;

        public int getBurstCapacity() {
            return burstCapacity;
        }

        public void setBurstCapacity(int burstCapacity) {
            this.burstCapacity = burstCapacity;
        }

        public int getRequestsPerMinute() {
            return requestsPerMinute;
        }

        public void setRequestsPerMinute(int requestsPerMinute) {
            this.requestsPerMinute = requestsPerMinute;
        }
    }

    public static class Application {
        private String baseUrl = "http://localhost:8080";
        private int scmAccountMinDays = 90;
        private int completionFileMaxSize = 2048;
        private int numLeaderboard = 10;
        private Tokens tokens = new Tokens();
        private Scm scm = new Scm();
        private KeyStorePrefixes keyStorePrefixes = new KeyStorePrefixes();

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public int getScmAccountMinDays() {
            return scmAccountMinDays;
        }

        public void setScmAccountMinDays(int scmAccountMinDays) {
            this.scmAccountMinDays = scmAccountMinDays;
        }

        public int getCompletionFileMaxSize() {
            return completionFileMaxSize;
        }

        public void setCompletionFileMaxSize(int completionFileMaxSize) {
            this.completionFileMaxSize = completionFileMaxSize;
        }

        public int getNumLeaderboard() {
            return numLeaderboard;
        }

        public void setNumLeaderboard(int numLeaderboard) {
            this.numLeaderboard = numLeaderboard;
        }

        public Tokens getTokens() {
            return tokens;
        }

        public void setTokens(Tokens tokens) {
            this.tokens = tokens;
        }

        public Scm getScm() {
            return scm;
        }

        public void setScm(Scm scm) {
            this.scm = scm;
        }

        public KeyStorePrefixes getKeyStorePrefixes() {
            return keyStorePrefixes;
        }

        public void setKeyStorePrefixes(KeyStorePrefixes keyStorePrefixes) {
            this.keyStorePrefixes = keyStorePrefixes;
        }

        public static class KeyStorePrefixes {
            private String event = "event";
            private String complete = "complete";
            private String orderSuccess = "order-success";
            private String egifter = "egifter";
            private String challenge = "challenge";

            public String getEvent() {
                return event;
            }

            public void setEvent(String event) {
                this.event = event;
            }

            public String getComplete() {
                return complete;
            }

            public void setComplete(String complete) {
                this.complete = complete;
            }

            public String getOrderSuccess() {
                return orderSuccess;
            }

            public void setOrderSuccess(String orderSuccess) {
                this.orderSuccess = orderSuccess;
            }

            public String getEgifter() {
                return egifter;
            }

            public void setEgifter(String egifter) {
                this.egifter = egifter;
            }

            public String getChallenge() {
                return challenge;
            }

            public void setChallenge(String challenge) {
                this.challenge = challenge;
            }
        }
    }

    public static class EGifter {
        private String apiBaseUrl;
        private String apiAccessToken;
        private String apiEmail;

        public String getApiBaseUrl() {
            return apiBaseUrl;
        }

        public void setApiBaseUrl(String apiBaseUrl) {
            this.apiBaseUrl = apiBaseUrl;
        }

        public String getApiAccessToken() {
            return apiAccessToken;
        }

        public void setApiAccessToken(String apiAccessToken) {
            this.apiAccessToken = apiAccessToken;
        }

        public String getApiEmail() {
            return apiEmail;
        }

        public void setApiEmail(String apiEmail) {
            this.apiEmail = apiEmail;
        }
    }

    public static class QuotaGuard {
        private String username;
        private String password;
        private String host;
        private int port;

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }
    }

    public static class RoboHash {
        private String baseUrl;
        private String set;
        private String size;
        private String format;
        private String bgset;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getSet() {
            return set;
        }

        public void setSet(String set) {
            this.set = set;
        }

        public String getSize() {
            return size;
        }

        public void setSize(String size) {
            this.size = size;
        }

        public String getFormat() {
            return format;
        }

        public void setFormat(String format) {
            this.format = format;
        }

        public String getBgset() {
            return bgset;
        }

        public void setBgset(String bgset) {
            this.bgset = bgset;
        }
    }
}