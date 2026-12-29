@interface MPMAsyncBlockTask : MPMAsyncTask

// block with a block as parameter, see #2406
+ (instancetype)asyncTaskWithBlock:(void (^)(id data, void(^completeBlock)(id resultData, NSError *error)))block;

- (void)run:(void (^)(void))block;

@end

@implementation SJPrompt

// method that returns a block, see #3232
- (void (^)(void (^ _Nonnull)(SJPromptConfig * _Nonnull)))update {
    return ^void(void(^block)(SJPromptConfig *config)) {
        if ( block ) block(self.config);
    };
}

@end
